package com.lazy.examsystem.organization.service;

import static com.lazy.examsystem.common.DomainException.require;
import static com.lazy.examsystem.common.permission.Capability.*;

import com.lazy.examsystem.common.DomainException;
import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.common.permission.PermissionGraph;
import com.lazy.examsystem.identity.service.OrganizationAccess;
import com.lazy.examsystem.organization.service.OrganizationService.ManagementContext;
import com.lazy.examsystem.persistence.OrgMapper;
import com.lazy.examsystem.persistence.Rows.Role;
import com.lazy.examsystem.persistence.SpaceMapper;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 管理可复用的机构配置模板及其应用流程。 */
@Service
public class OrganizationTemplates {
  public record NodeSpec(String key, String parent, String name) {}

  public record RoleSpec(
      String node, String name, List<Capability> capabilities, Map<String, Integer> spaces) {}

  public record Plan(
      String id,
      String name,
      List<NodeSpec> nodes,
      List<RoleSpec> roles,
      Map<String, String> spaces) {}

  public record Choice(Plan plan, boolean allowed, String reason) {}

  public record Applied(int nodes, int roles, int spaces) {}

  private static final String SCOPE = "scope";
  private static final Map<String, String> PRIVATE_SPACES =
      Map.of("bank", "教师题库", "learning", "学习资料", "archive", "正式成绩归档");
  private static final List<Plan> PLANS =
      List.of(
          school(false),
          school(true),
          training(false),
          training(true),
          singleRole("manager", manager(SCOPE, false)),
          singleRole("grading-manager", manager(SCOPE, true)),
          singleRole("organizer", organizer(SCOPE, true)),
          singleRole("teacher", teacher(SCOPE)),
          singleRole("grader", grader(SCOPE)),
          singleRole("student", student(SCOPE)));

  private final OrganizationService organizations;
  private final OrganizationAccess access;
  private final OrgMapper db;
  private final SpaceMapper spaceDb;

  public OrganizationTemplates(
      OrganizationService organizations,
      OrganizationAccess access,
      OrgMapper db,
      SpaceMapper spaceDb) {
    this.organizations = organizations;
    this.access = access;
    this.db = db;
    this.spaceDb = spaceDb;
  }

  private static RoleSpec manager(String node, boolean delegatesGrading) {
    return new RoleSpec(
        node,
        delegatesGrading ? "层级管理员（可授阅卷权）" : "层级管理员",
        delegatesGrading ? List.of(LEVEL_MANAGE, GRADE) : List.of(LEVEL_MANAGE),
        Map.of());
  }

  private static RoleSpec organizer(String node, boolean sharedArchive) {
    return new RoleSpec(
        node,
        "考试组织者",
        List.of(EXAM_ORGANIZE, QUIZ_ASSIGN, PAPER_ASSEMBLE),
        sharedArchive ? Map.of("bank", 1, "archive", 2) : Map.of("bank", 1));
  }

  private static RoleSpec teacher(String node) {
    return new RoleSpec(
        node,
        "任课教师",
        List.of(QUESTION_MAINTAIN, PAPER_ASSEMBLE, GRADE),
        Map.of("bank", 2, "learning", 2));
  }

  private static RoleSpec grader(String node) {
    return new RoleSpec(node, "阅卷助教", List.of(GRADE), Map.of());
  }

  private static RoleSpec student(String node) {
    return new RoleSpec(node, "学生", List.of(SELF_LEARN), Map.of("learning", 1));
  }

  private static Plan singleRole(String id, RoleSpec role) {
    return new Plan(id, role.name(), List.of(), List.of(role), PRIVATE_SPACES);
  }

  private static Plan school(boolean delegatesGrading) {
    return new Plan(
        delegatesGrading ? "school-local-grading" : "school",
        delegatesGrading ? "学校教务（班级授予阅卷权）" : "学校教务",
        List.of(
            new NodeSpec("department", SCOPE, "教学部"),
            new NodeSpec("grade", "department", "年级"),
            new NodeSpec("class-a", "grade", "一班"),
            new NodeSpec("class-b", "grade", "二班")),
        List.of(
            manager("department", false),
            manager("grade", false),
            organizer("grade", true),
            manager("class-a", delegatesGrading),
            organizer("class-a", false),
            teacher("class-a"),
            grader("class-a"),
            student("class-a"),
            manager("class-b", delegatesGrading),
            organizer("class-b", false),
            teacher("class-b"),
            grader("class-b"),
            student("class-b")),
        PRIVATE_SPACES);
  }

  private static Plan training(boolean delegatesGrading) {
    return new Plan(
        delegatesGrading ? "training-local-grading" : "training",
        delegatesGrading ? "培训项目（班级授予阅卷权）" : "培训项目",
        List.of(new NodeSpec("project", SCOPE, "培训项目"), new NodeSpec("class", "project", "培训班")),
        List.of(
            manager("project", false),
            organizer("project", true),
            manager("class", delegatesGrading),
            teacher("class"),
            grader("class"),
            student("class")),
        PRIVATE_SPACES);
  }

  private static Optional<Role> qualified(PermissionGraph graph, List<Role> managers, Plan plan) {
    return managers.stream()
        .filter(
            manager ->
                plan.roles().stream()
                    .flatMap(role -> role.capabilities().stream())
                    .allMatch(code -> graph.capability(manager.id(), code)))
        .findFirst();
  }

  @Transactional(readOnly = true)
  public List<Choice> catalog(String org, String actor, String scope) {
    var member = access.member(org, actor);
    var graph = access.graph(org, member.id());
    var managers = new ManagementContext(scope, null).managers(graph, member.id(), scope);
    return PLANS.stream()
        .map(
            plan -> {
              boolean allowed = qualified(graph, managers, plan).isPresent();
              return new Choice(plan, allowed, allowed ? "" : "需要本层一个管理身份持有模板涉及的全部功能权限");
            })
        .toList();
  }

  /**
   * OrganizationCommands holds the organization lock and applies the whole template in one
   * transaction.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public Applied apply(
      String org,
      String actor,
      String scope,
      String template,
      String branchName,
      boolean includeSpaces) {
    var plan =
        PLANS.stream()
            .filter(item -> item.id().equals(template))
            .findFirst()
            .orElseThrow(() -> new DomainException(404, "推荐模板不存在"));
    var graph = access.graph(org);
    var member = access.member(org, actor);
    var managers = new ManagementContext(scope, null).managers(graph, member.id(), scope);
    var manager =
        qualified(graph, managers, plan)
            .orElseThrow(() -> new DomainException(403, "本层管理身份无权完整应用此模板"));
    var context = new ManagementContext(null, manager.id());
    boolean structure = !plan.nodes().isEmpty();
    require(branchName == null || structure, 400, "身份模板无需填写分支名称");
    require(
        !includeSpaces || (structure && graph.nodes.get(scope).parentId() == null),
        403,
        "只有机构根层级的结构模板可以创建推荐私有空间");

    Map<String, String> nodes = new HashMap<>();
    nodes.put(SCOPE, scope);
    String prefix = null;
    if (structure) {
      prefix = branchName == null ? plan.nodes().getFirst().name() : branchName.strip();
      require(!prefix.isBlank() && prefix.length() <= 100, 400, "新分支名称须为 1 至 100 字");
      final String name = prefix;
      require(
          graph.nodes.values().stream()
              .noneMatch(
                  node -> scope.equals(node.parentId()) && name.equalsIgnoreCase(node.name())),
          409,
          "当前层级已有同名分支");
    } else {
      String name = plan.roles().getFirst().name();
      require(
          graph.roles.values().stream()
              .noneMatch(role -> scope.equals(role.nodeId()) && name.equalsIgnoreCase(role.name())),
          409,
          "当前层级已有同名身份");
    }

    Map<String, String> spaces = new LinkedHashMap<>();
    if (includeSpaces) {
      for (var key : plan.spaces().keySet().stream().sorted().toList()) {
        String name = prefix + " · " + plan.spaces().get(key);
        require(spaceDb.existsByName(org, name) == 0, 409, "已有同名空间 " + name);
        spaces.put(key, organizations.createSpace(org, actor, context, name));
      }
    }

    for (var node : plan.nodes()) {
      String name = SCOPE.equals(node.parent()) ? prefix : node.name();
      nodes.put(
          node.key(),
          organizations.addNode(org, actor, context, nodes.get(node.parent()), name).id());
    }
    for (var role : plan.roles()) {
      var created =
          organizations.addRole(org, actor, context, nodes.get(role.node()), null, role.name());
      for (Capability code : role.capabilities())
        organizations.configure(org, actor, context, created.id(), code, true);
      if (includeSpaces) {
        for (var grant : role.spaces().entrySet()) {
          organizations.configureSpace(
              org, actor, context, created.id(), spaces.get(grant.getKey()), grant.getValue());
        }
      }
    }
    return new Applied(plan.nodes().size(), plan.roles().size(), spaces.size());
  }
}
