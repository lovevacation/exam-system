package com.lazy.examsystem.organization.service;

import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.common.*;
import com.lazy.examsystem.identity.OrganizationAccess;
import com.lazy.examsystem.organization.*;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.Rows.*;
import java.util.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class OrganizationService {
  private final OrganizationAccess organization;
  private final OrgMapper db;
  private final PasswordEncoder encoder;
  private final com.lazy.examsystem.persistence.SpaceMapper spaceMapper;
  private final com.lazy.examsystem.space.SpaceAccess spaceAccess;

  public OrganizationService(
      OrganizationAccess organization,
      OrgMapper db,
      PasswordEncoder encoder,
      com.lazy.examsystem.persistence.SpaceMapper spaceMapper,
      com.lazy.examsystem.space.SpaceAccess spaceAccess) {
    this.organization = organization;
    this.db = db;
    this.spaceMapper = spaceMapper;
    this.spaceAccess = spaceAccess;
    this.encoder = encoder;
  }

  public static String id() {
    return UUID.randomUUID().toString();
  }

  public Account actor(String id) {
    Account a = db.account(id);
    require(a != null && a.active(), 403, "账号无效");
    return a;
  }

  private void platform(String actor) {
    require(actor(actor).platformAdmin(), 403, "需要平台管理资格");
  }

  public String createAccount(String actor, String login, String password) {
    platform(actor);
    require(
        password != null
            && password.length() >= 12
            && password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 72,
        400,
        "密码需至少12字符且不超过72字节");
    require(db.accountByLogin(login) == null, 409, "账号已存在");
    String id = id();
    db.insertAccount(new Account(id, login, encoder.encode(password), false, true));
    return id;
  }

  public Organization create(String actor, String name, String accountId) {
    platform(actor);
    actor(accountId);
    String org = id(), root = id(), role = id(), member = id();
    var o = new Organization(org, name, root, 0);
    db.insertOrg(o);
    db.insertNode(new Node(root, org, null, name));
    db.insertMember(new Member(member, org, accountId, name + "管理", true));
    db.insertRole(new Role(role, org, root, null, "机构管理", true));
    db.assign(org, role, member);
    for (Capability c : Capability.values()) db.grant(org, role, c.name(), true);
    audit(org, actor, "INITIALIZE", org, "初始管理权限包：全部现行业务包");
    return o;
  }

  public Member member(String org, String actor) {
    return organization.member(org, actor);
  }

  public PermissionGraph graph(String org) {
    return organization.graph(org);
  }

  private Organization lock(String org, String actor) {
    require(db.lock(org) != null, 404, "机构不存在");
    member(org, actor);
    return db.lock(org);
  }

  private void audit(String org, String actor, String action, String target, String detail) {
    db.audit(id(), org, actor, action, target, detail);
    db.bump(org);
  }

  public record ManagementContext(String contextNodeId, String actorRole) {
    public ManagementContext {
      require((contextNodeId == null) != (actorRole == null), 400, "请选择一个操作层级或原管理身份");
    }

    List<Role> managers(PermissionGraph graph, String member, String targetNode) {
      if (actorRole != null) return List.of(graph.manager(member, actorRole, targetNode));
      return graph.managersAt(member, contextNodeId, targetNode);
    }
  }

  public Member addMember(
      String org, String actor, String actorRole, String accountId, String name) {
    return addMember(org, actor, new ManagementContext(null, actorRole), accountId, name);
  }

  public Member addMember(
      String org, String actor, ManagementContext context, String accountId, String name) {
    lock(org, actor);
    var g = graph(org);
    context.managers(
        g,
        member(org, actor).id(),
        context.contextNodeId() != null
            ? context.contextNodeId()
            : g.role(context.actorRole()).nodeId());
    actor(accountId);
    require(db.members(org).stream().noneMatch(m -> m.accountId().equals(accountId)), 409, "人员已存在");
    var m = new Member(id(), org, accountId, name, true);
    db.insertMember(m);
    audit(org, actor, "ADD_MEMBER", m.id(), name);
    return m;
  }

  public Node addNode(String org, String actor, String actorRole, String parent, String name) {
    return addNode(org, actor, new ManagementContext(null, actorRole), parent, name);
  }

  public Node addNode(
      String org, String actor, ManagementContext context, String parent, String name) {
    lock(org, actor);
    context.managers(graph(org), member(org, actor).id(), parent);
    var n = new Node(id(), org, parent, name);
    db.insertNode(n);
    audit(org, actor, "CREATE_NODE", n.id(), parent);
    return n;
  }

  public Role addRole(
      String org, String actor, String actorRole, String node, String parent, String name) {
    return addRole(org, actor, new ManagementContext(null, actorRole), node, parent, name);
  }

  public Role addRole(
      String org,
      String actor,
      ManagementContext context,
      String node,
      String parent,
      String name) {
    lock(org, actor);
    var g = graph(org);
    var managers = context.managers(g, member(org, actor).id(), node);
    if (parent != null) {
      Role p = g.role(parent);
      require(g.inside(node, p.nodeId()), 400, "只能继承本组或上级身份");
      require(
          managers.stream().anyMatch(m -> canDelegate(org, g, m, parent, false)),
          403,
          "继承能力或空间档位超过管理身份");
    }
    var r = new Role(id(), org, node, parent, name, true);
    db.insertRole(r);
    audit(org, actor, "CREATE_ROLE", r.id(), name);
    return r;
  }

  public void configure(
      String org, String actor, String actorRole, String target, Capability code, Boolean allowed) {
    configure(org, actor, new ManagementContext(null, actorRole), target, code, allowed);
  }

  public void configure(
      String org,
      String actor,
      ManagementContext context,
      String target,
      Capability code,
      Boolean allowed) {
    lock(org, actor);
    var g = graph(org);
    Role t = g.role(target);
    var managers = context.managers(g, member(org, actor).id(), t.nodeId());
    require(managers.stream().anyMatch(m -> g.capability(m.id(), code)), 403, "管理身份未持有该权限");
    db.deleteGrant(org, target, code.name());
    if (allowed != null) db.grant(org, target, code.name(), allowed);
    preserveSelfContexts(org, member(org, actor).id(), g);
    preserveManagers(org);
    audit(
        org,
        actor,
        "SET_CAPABILITY",
        target,
        "before=" + dbGrant(g, target, code) + "; after=" + allowed);
  }

  private String dbGrant(PermissionGraph g, String target, Capability code) {
    return "effective:" + g.capability(target, code);
  }

  public List<Audit> audits(String org, String actor, String actorRole) {
    return audits(org, actor, actorRole, 100, 0);
  }

  public List<Audit> audits(String org, String actor, String actorRole, int limit, int offset) {
    return audits(org, actor, new ManagementContext(null, actorRole), limit, offset);
  }

  public List<Audit> audits(
      String org, String actor, ManagementContext context, int limit, int offset) {
    var m = member(org, actor);
    var o = db.lock(org);
    require(o != null, 404, "机构不存在");
    context.managers(graph(org), m.id(), o.rootNodeId());
    require(limit >= 1 && limit <= 100 && offset >= 0, 400, "limit 须在 1 到 100 之间，offset 须为非负数");
    return db.auditPage(org, limit, offset);
  }

  public void appointment(
      String org,
      String actor,
      String actorRole,
      String target,
      String targetMember,
      boolean assign) {
    appointment(org, actor, new ManagementContext(null, actorRole), target, targetMember, assign);
  }

  public void appointment(
      String org,
      String actor,
      ManagementContext context,
      String target,
      String targetMember,
      boolean assign) {
    lock(org, actor);
    var g = graph(org);
    var t = g.role(target);
    var own = member(org, actor);
    var managers = context.managers(g, own.id(), t.nodeId());
    require(
        db.members(org).stream().anyMatch(m -> m.id().equals(targetMember) && m.active()),
        404,
        "人员不存在");
    if (assign) {
      managers = managers.stream().filter(m -> canDelegate(org, g, m, target, true)).toList();
      require(!managers.isEmpty(), 403, "无权授出该身份能力或空间档位");
      if (g.assignments.stream()
          .noneMatch(a -> a.roleId().equals(target) && a.memberId().equals(targetMember)))
        db.assign(org, target, targetMember);
    } else {
      require(!g.inheritedMember(targetMember, target), 409, "成员仍满足继承条件，请调整人员归属或上层划分");
      db.unassign(org, target, targetMember);
      if (own.id().equals(targetMember) && g.local(target, Capability.LEVEL_MANAGE))
        require(hasManager(org, t.nodeId(), own.id()), 409, "自退前需要同组接任管理");
    }
    validatePersonChange(org, managers, targetMember, g, graph(org));
    preserveSelfContexts(org, own.id(), g);
    preserveManagers(org);
    audit(org, actor, assign ? "APPOINT" : "REMOVE_APPOINTMENT", target, targetMember);
  }

  private boolean canDelegate(
      String org, PermissionGraph g, Role manager, String target, boolean includeContextual) {
    for (Capability c : Capability.values())
      if ((includeContextual || !c.contextual)
          && g.capability(target, c)
          && !g.capability(manager.id(), c)) return false;
    return db.accesses(org).stream()
        .allMatch(a -> g.level(target, a.spaceId()) <= g.level(manager.id(), a.spaceId()));
  }

  private void validatePersonChange(
      String org,
      List<Role> managers,
      String member,
      PermissionGraph before,
      PermissionGraph after) {
    require(
        managers.stream().anyMatch(m -> permitsPersonChange(org, m, member, before, after)),
        403,
        "人员变更将间接授出超出管理身份的权限或空间档位");
  }

  private boolean permitsPersonChange(
      String org, Role manager, String member, PermissionGraph before, PermissionGraph after) {
    for (Capability c : Capability.values()) {
      if (!c.contextual
          && after.allowed(member, "", c)
          && !before.allowed(member, "", c)
          && !before.capability(manager.id(), c)) return false;
      if (c.contextual)
        for (Role r : after.held(member))
          if (after.local(r.id(), c)
              && !before.allowed(member, r.nodeId(), c)
              && (!before.inside(r.nodeId(), manager.nodeId())
                  || !before.capability(manager.id(), c))) return false;
    }
    for (var a : db.accesses(org))
      if (after.memberLevel(member, a.spaceId()) > before.memberLevel(member, a.spaceId())
          && after.memberLevel(member, a.spaceId()) > before.level(manager.id(), a.spaceId()))
        return false;
    return true;
  }

  public void nodeMembership(
      String org,
      String actor,
      String actorRole,
      String node,
      String targetMember,
      boolean assigned) {
    nodeMembership(
        org, actor, new ManagementContext(null, actorRole), node, targetMember, assigned);
  }

  public void nodeMembership(
      String org,
      String actor,
      ManagementContext context,
      String node,
      String targetMember,
      boolean assigned) {
    lock(org, actor);
    var before = graph(org);
    var own = member(org, actor);
    var manager = context.managers(before, own.id(), node);
    require(
        db.members(org).stream().anyMatch(m -> m.active() && m.id().equals(targetMember)),
        404,
        "人员不存在");
    boolean exists =
        db.memberships(org).stream()
            .anyMatch(m -> m.nodeId().equals(node) && m.memberId().equals(targetMember));
    if (assigned && !exists) db.joinNode(org, node, targetMember);
    if (!assigned && exists) db.leaveNode(org, node, targetMember);
    validatePersonChange(org, manager, targetMember, before, graph(org));
    preserveSelfContexts(org, own.id(), before);
    preserveManagers(org);
    audit(org, actor, assigned ? "JOIN_NODE" : "LEAVE_NODE", node, targetMember);
  }

  public record IdentityMember(
      String memberId, boolean explicit, boolean inherited, boolean enabled) {}

  public List<IdentityMember> identityMembers(String org, String actor, String role) {
    member(org, actor);
    var g = graph(org);
    var r = g.role(role);
    return db.members(org).stream()
        .filter(Member::active)
        .filter(m -> g.explicitlyAssigned(m.id(), role) || g.inheritedMember(m.id(), role))
        .map(
            m ->
                new IdentityMember(
                    m.id(),
                    g.explicitlyAssigned(m.id(), role),
                    g.inheritedMember(m.id(), role),
                    r.enabled()))
        .toList();
  }

  private void preserveSelfContexts(String org, String member, PermissionGraph before) {
    var after = graph(org);
    for (Role r : before.held(member))
      if (before.local(r.id(), Capability.LEVEL_MANAGE)
          && !after.allowed(member, r.nodeId(), Capability.LEVEL_MANAGE))
        require(hasManager(org, r.nodeId(), member), 409, "自退前需要同组接任管理");
  }

  private boolean hasManager(String org, String node, String excluded) {
    var g = graph(org);
    return db.members(org).stream()
        .filter(m -> m.active() && !m.id().equals(excluded))
        .filter(
            m -> {
              var a = db.account(m.accountId());
              return a != null && a.active();
            })
        .anyMatch(m -> g.allowed(m.id(), node, Capability.LEVEL_MANAGE));
  }

  private void preserveManagers(String org) {
    require(hasManager(org, db.lock(org).rootNodeId(), ""), 409, "机构必须保留有效根管理");
  }

  public Map<String, Object> view(String org, String actor) {
    member(org, actor);
    return Map.of(
        "policyRevision",
        db.lock(org).policyRevision(),
        "learningPolicy",
        Optional.ofNullable(db.learningPolicy(org)),
        "members",
        db.members(org),
        "nodes",
        db.nodes(org),
        "roles",
        db.roles(org),
        "assignments",
        db.assignments(org),
        "nodeMemberships",
        db.memberships(org));
  }

  public Map<String, Object> permissions(String org, String actor, String node, String space) {
    var m = member(org, actor);
    var g = graph(org);
    require(g.nodes.containsKey(node), 404, "节点不存在");
    Map<String, Object> out = new LinkedHashMap<>();
    for (Capability c : Capability.values()) out.put(c.name(), g.allowsOperation(m.id(), node, c));
    if (space != null) {
      var target = spaceMapper.space(org, space);
      require(
          target != null
              && target.status() != com.lazy.examsystem.persistence.SpaceRows.Status.DELETED,
          404,
          "空间不存在");
      out.put("spaceLevel", spaceAccess.effectiveLevel(target, g.memberLevel(m.id(), space)));
    }
    return out;
  }

  public String createSpace(String org, String actor, String actorRole, String name) {
    return createSpace(org, actor, new ManagementContext(null, actorRole), name);
  }

  public String createSpace(String org, String actor, ManagementContext context, String name) {
    var o = lock(org, actor);
    var manager = context.managers(graph(org), member(org, actor).id(), o.rootNodeId()).getFirst();
    String s = id();
    db.insertSpace(s, org, name);
    db.access(org, manager.id(), s, 3);
    audit(org, actor, "CREATE_SPACE", s, name);
    return s;
  }

  public void configureSpace(
      String org, String actor, String actorRole, String target, String space, Integer level) {
    configureSpace(org, actor, new ManagementContext(null, actorRole), target, space, level);
  }

  public void configureSpace(
      String org,
      String actor,
      ManagementContext context,
      String target,
      String space,
      Integer level) {
    lock(org, actor);
    var g = graph(org);
    var managers = context.managers(g, member(org, actor).id(), g.role(target).nodeId());
    require(
        db.spaceExists(org, space) == 1
            && spaceMapper.space(org, space).status()
                != com.lazy.examsystem.persistence.SpaceRows.Status.DELETED,
        404,
        "空间不存在");
    int desired =
        level != null
            ? level
            : (g.role(target).parentRoleId() == null
                ? 0
                : g.level(g.role(target).parentRoleId(), space));
    require(
        managers.stream()
            .anyMatch(m -> g.level(m.id(), space) > 0 && desired <= g.level(m.id(), space)),
        403,
        "空间档位不能超授");
    db.deleteAccess(org, target, space);
    if (level != null) db.access(org, target, space, level);
    audit(org, actor, "SET_SPACE_ACCESS", target, space + "=" + level);
  }

  public void learningPolicy(
      String org, String actor, ManagementContext context, long revision, int session, int score) {
    var o = lock(org, actor);
    context.managers(graph(org), member(org, actor).id(), o.rootNodeId());
    require(o.policyRevision() == revision, 409, "机构策略已变化");
    require(session > 0 && session <= 86400 && score >= session && score <= 31536000, 400, "期限无效");
    db.clearLearningPolicy(org);
    db.setLearningPolicy(org, session, score);
    audit(org, actor, "SET_LEARNING_POLICY", org, session + "/" + score);
  }
}
