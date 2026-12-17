package com.lazy.examsystem.organization.service;

import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.common.*;
import com.lazy.examsystem.common.logging.RequestTrace;
import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.common.permission.PermissionGraph;
import com.lazy.examsystem.identity.service.OrganizationAccess;
import com.lazy.examsystem.organization.model.PlatformAuditEvent;
import com.lazy.examsystem.organization.persistence.PlatformAuditMapper;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.Rows.*;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 协调机构初始化、人员管理、权限变更和审计事务。 */
@Service
@Transactional
public class OrganizationService {
  private final OrganizationAccess organization;
  private final OrgMapper db;
  private final PlatformAuditMapper platformAudits;
  private final PasswordEncoder encoder;
  private final com.lazy.examsystem.persistence.SpaceMapper spaceMapper;
  private final com.lazy.examsystem.space.service.SpaceAccess spaceAccess;

  public OrganizationService(
      OrganizationAccess organization,
      OrgMapper db,
      PlatformAuditMapper platformAudits,
      PasswordEncoder encoder,
      com.lazy.examsystem.persistence.SpaceMapper spaceMapper,
      com.lazy.examsystem.space.service.SpaceAccess spaceAccess) {
    this.organization = organization;
    this.db = db;
    this.platformAudits = platformAudits;
    this.spaceMapper = spaceMapper;
    this.spaceAccess = spaceAccess;
    this.encoder = encoder;
  }

  public static String id() {
    return UUID.randomUUID().toString();
  }

  public Account actor(String id) {
    Account a = db.account(id);
    require(a != null && (organization.gatewayAuthenticated(id) || a.active()), 403, "账号无效");
    return a;
  }

  public record PlatformAccess(String accountId, boolean platformAdmin, String login) {}

  public PlatformAccess platformAccess(String id) {
    var account = actor(id);
    return new PlatformAccess(account.id(), account.platformAdmin(), account.loginKey());
  }

  void platform(String actor) {
    require(actor(actor).platformAdmin(), 403, "需要平台管理资格");
  }

  @Transactional(readOnly = true)
  public List<PlatformAuditEvent> platformAudit(
      String actor, int limit, int offset, LocalDateTime beforeAt, String beforeId) {
    platform(actor);
    validateAuditPage(limit, offset, beforeAt, beforeId);
    return platformAudits.page(limit, offset, beforeAt, beforeId);
  }

  private static void validateAuditPage(int limit, int offset, LocalDateTime beforeAt, String beforeId) {
    require(limit >= 1 && limit <= 100 && offset >= 0, 400, "分页参数不合法");
    require((beforeAt == null) == (beforeId == null), 400, "审计游标不完整");
    if (beforeId != null) {
      require(offset == 0 && !beforeId.isBlank() && beforeId.length() <= 36, 400, "审计游标不合法");
    }
  }

  void auditPlatform(String actor, String action, String target) {
    platformAudits.insert(id(), actor, action, target, RequestTrace.current());
  }

  public record AccountSummary(String id, String login) {}

  public AccountSummary lookupAccount(String actor, String login) {
    platform(actor);
    require(!login.isBlank() && login.length() <= 200, 400, "登录名不合法");
    var account = db.accountByLogin(login);
    require(account != null && account.active(), 404, "未找到有效账号");
    return new AccountSummary(account.id(), account.loginKey());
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
    auditPlatform(actor, "CREATE_ACCOUNT", id);
    return id;
  }

  public Organization create(String actor, String name, String accountId) {
    platform(actor);
    require(organization.activeAccount(accountId), 403, "账号无效");
    String org = id(), root = id(), role = id(), member = id();
    var o = new Organization(org, name, root, 0);
    db.insertOrg(o);
    db.insertNode(new Node(root, org, null, name));
    db.insertMember(new Member(member, org, accountId, name + "管理", true));
    int mask = 0;
    for (Capability c : Capability.values()) mask |= c.bit;
    db.insertRole(new Role(role, org, root, null, "机构管理", true), mask);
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
    var row = db.lock(org);
    require(row != null, 404, "机构不存在");
    member(org, actor);
    return row;
  }

  private void audit(String org, String actor, String action, String target, String detail) {
    db.audit(id(), org, actor, action, target, detail);
    db.bump(org);
  }

  /** 操作层级用于查找一个独立满足授权条件的管理身份，兼容调用可以直接指定已有身份。 */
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
    require(organization.activeAccount(accountId), 403, "账号无效");
    return registerMember(org, actor, accountId, name);
  }

  private Member registerMember(String org, String actor, String accountId, String name) {
    require(db.boundAccounts(org, accountId) == 0, 409, "人员已存在");
    var m = new Member(id(), org, accountId, name, true);
    db.insertMember(m);
    audit(org, actor, "ADD_MEMBER", m.id(), name);
    return m;
  }

  public Member addMemberByLogin(
      String org, String actor, ManagementContext context, String login, String name) {
    lock(org, actor);
    context.managers(graph(org), member(org, actor).id(), context.contextNodeId());
    var account = db.accountByLogin(login);
    require(account != null && account.active(), 404, "未找到有效账号");
    return registerMember(org, actor, account.id(), name);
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
          managers.stream().anyMatch(m -> canDelegate(g, m, parent, false)),
          403,
          "继承能力或空间档位超过管理身份");
    }
    var r = new Role(id(), org, node, parent, name, true);
    db.insertRole(r, CapabilityProjection.inherited(g, parent));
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
    CapabilityProjection.configure(db, org, g, t, code, allowed);
    // 单项配置中仅 LEVEL_MANAGE 会改变管理资格，其他项可复用原图核验根管理。
    var management = code == Capability.LEVEL_MANAGE ? graph(org) : g;
    preserveSelfContexts(org, member(org, actor).id(), g, management);
    preserveManagers(org, management);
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

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<Audit> audits(String org, String actor, String actorRole) {
    return audits(org, actor, actorRole, 100, 0);
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<Audit> audits(String org, String actor, String actorRole, int limit, int offset) {
    return audits(org, actor, new ManagementContext(null, actorRole), limit, offset);
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<Audit> audits(
      String org, String actor, ManagementContext context, int limit, int offset) {
    return audits(org, actor, context, limit, offset, null, null, null, null, null);
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<Audit> audits(
      String org,
      String actor,
      ManagementContext context,
      int limit,
      int offset,
      String action,
      String target,
      String by,
      LocalDateTime beforeAt,
      String beforeId) {
    var m = member(org, actor);
    String root = db.rootNodeId(org);
    require(root != null, 404, "机构不存在");
    context.managers(graph(org), m.id(), root);
    validateAuditPage(limit, offset, beforeAt, beforeId);
    return db.filteredAudit(org, action, target, by, limit, offset, beforeAt, beforeId);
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
    var targetRow = db.memberById(org, targetMember);
    require(targetRow != null && targetRow.id().equals(targetMember) && targetRow.active(),
        404, "人员不存在");
    if (assign) {
      managers = managers.stream().filter(m -> canDelegate(g, m, target, true)).toList();
      require(!managers.isEmpty(), 403, "无权授出该身份能力或空间档位");
      if (g.assignments.stream()
          .noneMatch(a -> a.roleId().equals(target) && a.memberId().equals(targetMember)))
        db.assign(org, target, targetMember);
    } else {
      require(!g.inheritedMember(targetMember, target), 409, "成员仍满足继承条件，请调整人员归属或上层划分");
      db.unassign(org, target, targetMember);
    }
    var after = graph(org);
    if (!assign && own.id().equals(targetMember) && g.local(target, Capability.LEVEL_MANAGE))
      require(hasManager(org, t.nodeId(), own.id(), after), 409, "自退前需要同组接任管理");
    validatePersonChange(managers, targetMember, g, after);
    preserveSelfContexts(org, own.id(), g, after);
    preserveManagers(org, after);
    audit(org, actor, assign ? "APPOINT" : "REMOVE_APPOINTMENT", target, targetMember);
  }

  private boolean canDelegate(
      PermissionGraph g, Role manager, String target, boolean includeContextual) {
    for (Capability c : Capability.values())
      if ((includeContextual || !c.contextual)
          && g.capability(target, c)
          && !g.capability(manager.id(), c)) return false;
    return g.spaceIds().stream()
        .allMatch(space -> g.level(target, space) <= g.level(manager.id(), space));
  }

  /** 任职或归属变化可能触发身份继承，比较变更前后以校验间接增权。 */
  private void validatePersonChange(
      List<Role> managers,
      String member,
      PermissionGraph before,
      PermissionGraph after) {
    var spaces = changedGraphSpaces(before, after);
    require(
        managers.stream().anyMatch(m -> permitsPersonChange(spaces, m, member, before, after)),
        403,
        "人员变更将间接授出超出管理身份的权限或空间档位");
  }

  private Set<String> changedGraphSpaces(PermissionGraph before, PermissionGraph after) {
    Set<String> spaces = new HashSet<>(before.spaceIds());
    spaces.addAll(after.spaceIds());
    return spaces;
  }

  private boolean permitsPersonChange(
      Set<String> spaces, Role manager, String member, PermissionGraph before, PermissionGraph after) {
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
    for (String space : spaces) {
      int next = after.memberLevel(member, space);
      if (next > before.memberLevel(member, space) && next > before.level(manager.id(), space))
        return false;
    }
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
    affiliation(org, actor, context, node, targetMember, null, assigned);
  }

  public void affiliation(
      String org,
      String actor,
      ManagementContext context,
      String node,
      String targetMember,
      OrgMapper.Category category,
      boolean assigned) {
    lock(org, actor);
    var before = graph(org);
    var own = member(org, actor);
    var manager = context.managers(before, own.id(), node);
    var targetRow = db.memberById(org, targetMember);
    require(targetRow != null && targetRow.id().equals(targetMember) && targetRow.active(),
        404, "人员不存在");
    boolean exists =
        db.memberships(org).stream()
            .anyMatch(m -> m.nodeId().equals(node) && m.memberId().equals(targetMember));
    if (category == null && !assigned) db.leaveCategories(org, node, targetMember);
    else {
      var value = category == null ? OrgMapper.Category.OTHER : category;
      db.removeCategory(org, node, targetMember, value);
      db.category(org, node, targetMember, value, assigned);
    }
    boolean current =
        db.affiliations(org).stream()
            .anyMatch(
                a -> a.active() && a.nodeId().equals(node) && a.memberId().equals(targetMember));
    if (current && !exists) db.joinNode(org, node, targetMember);
    if (!current && exists) db.leaveNode(org, node, targetMember);
    var after = graph(org);
    validatePersonChange(manager, targetMember, before, after);
    preserveSelfContexts(org, own.id(), before, after);
    preserveManagers(org, after);
    audit(org, actor, assigned ? "JOIN_NODE" : "LEAVE_NODE", node, targetMember);
  }

  public enum MemberAction {
    ENABLE,
    DISABLE,
    UNBIND
  }

  public void memberState(
      String org,
      String actor,
      ManagementContext context,
      String target,
      MemberAction action,
      long revision) {
    var o = lock(org, actor);
    require(o.policyRevision() == revision, 409, "机构策略已变化");
    var g = graph(org);
    var own = member(org, actor);
    var managers = context.managers(g, own.id(), o.rootNodeId());
    var m = db.memberById(org, target);
    require(m != null && m.id().equals(target), 404, "人员不存在");
    boolean enabled = action == MemberAction.ENABLE;
    if (enabled) {
      require(m.accountId() != null && db.account(m.accountId()).active(), 409, "需要有效绑定账号");
      require(
          managers.stream()
              .anyMatch(
                  manager ->
                      g.held(target).stream()
                          .allMatch(r -> canDelegate(g, manager, r.id(), true))),
          403,
          "无权恢复该人员的权限");
    }
    if (action == MemberAction.UNBIND && m.accountId() != null)
      db.rememberBinding(org, target, m.accountId());
    db.memberState(org, target, action == MemberAction.UNBIND ? null : m.accountId(), enabled);
    if (!enabled && own.id().equals(target))
      for (var r : g.held(target))
        if (g.local(r.id(), Capability.LEVEL_MANAGE))
          require(hasManager(org, r.nodeId(), target, g), 409, "自退需要同组接任者");
    preserveManagers(org, g);
    audit(org, actor, "MEMBER_" + action, target, m.name());
  }

  public void claimPreviousBinding(String org, String actor, String member) {
    require(db.lock(org) != null, 404, "机构不存在");
    require(organization.authenticatedAccount(actor), 403, "账号无效");
    require(db.claimPreviousBinding(org, member, actor) == 1, 403, "需要原绑定账号本人验证");
    require(db.boundAccounts(org, actor) == 0, 409, "账号已绑定其他人员");
    require(db.restoreUnboundMember(org, member, actor) == 1, 409, "人员绑定状态已变化");
    audit(org, actor, "RECLAIM_BINDING", member, "原账号确认，等待恢复人员资格");
  }

  @Transactional(readOnly = true)
  public List<OrgMapper.PreviousBinding> previousBindings(String actor, int limit, int offset) {
    require(organization.authenticatedAccount(actor), 403, "账号无效");
    require(limit >= 1 && limit <= 100 && offset >= 0 && offset <= 100000, 400, "分页参数不合法");
    return db.previousBindings(actor, limit, offset);
  }

  public void roleState(
      String org,
      String actor,
      ManagementContext context,
      String role,
      String parent,
      boolean enabled,
      boolean deleted,
      long revision) {
    var o = lock(org, actor);
    require(o.policyRevision() == revision, 409, "机构策略已变化");
    var before = graph(org);
    var own = member(org, actor);
    var r = before.role(role);
    var managers = context.managers(before, own.id(), r.nodeId());
    if (parent != null) {
      var p = before.role(parent);
      require(
          before.inside(r.nodeId(), p.nodeId())
              && before.chain(parent).stream().noneMatch(x -> x.id().equals(role)),
          409,
          "父身份层级非法或形成环");
    }
    if (deleted)
      require(
          before.assignments.stream().noneMatch(a -> a.roleId().equals(role))
              && before.roles.values().stream().noneMatch(x -> role.equals(x.parentRoleId())),
          409,
          "请先处理任命及子身份引用");
    db.roleState(org, role, parent, enabled, deleted);
    if (deleted) {
      db.clearGrants(org, role);
      db.clearAccess(org, role);
    } else if (!Objects.equals(parent, r.parentRoleId())) {
      CapabilityProjection.reparent(db, org, before, role, parent);
    }
    var after = graph(org);
    var spaces = changedGraphSpaces(before, after);
    var candidates =
        managers.stream()
            .filter(
                manager ->
                    after.roles.values().stream()
                        .filter(
                            x -> after.chain(x.id()).stream().anyMatch(y -> y.id().equals(role)))
                        .allMatch(
                            x -> {
                              for (var c : Capability.values())
                                if (after.capability(x.id(), c)
                                    && !before.capability(x.id(), c)
                                    && !before.capability(manager.id(), c)) return false;
                              return spaces.stream()
                                  .allMatch(
                                      space ->
                                          after.level(x.id(), space)
                                              <= Math.max(
                                                  before.level(x.id(), space),
                                                  before.level(manager.id(), space)));
                            }))
            .filter(
                manager ->
                    db.members(org).stream()
                        .allMatch(m -> permitsPersonChange(spaces, manager, m.id(), before, after)))
            .toList();
    require(!candidates.isEmpty(), 403, "身份变化超出可授范围");
    preserveSelfContexts(org, own.id(), before, after);
    preserveManagers(org, after);
    audit(org, actor, "SET_ROLE_STATE", role, "enabled=" + enabled + ",deleted=" + deleted);
  }

  public void nodeState(
      String org,
      String actor,
      ManagementContext context,
      String node,
      String parent,
      boolean deleted,
      long revision) {
    var o = lock(org, actor);
    require(o.policyRevision() == revision, 409, "机构策略已变化");
    var before = graph(org);
    var own = member(org, actor);
    var n = before.nodes.get(node);
    require(n != null, 404, "节点不存在");
    var managers =
        context.managers(before, own.id(), node).stream()
            .filter(m -> !node.equals(m.nodeId()))
            .toList();
    require(!managers.isEmpty(), 403, "只能操作严格下级");
    if (deleted) {
      require(
          before.nodes.values().stream().noneMatch(x -> node.equals(x.parentId()))
              && before.roles.values().stream().noneMatch(x -> node.equals(x.nodeId()))
              && db.memberships(org).stream().noneMatch(x -> node.equals(x.nodeId())),
          409,
          "请先处理下级、身份及人员归属");
      parent = n.parentId();
    } else {
      require(before.nodes.containsKey(parent) && !before.inside(parent, node), 409, "目标节点不存在或形成环");
      String dest = parent;
      managers = managers.stream().filter(m -> before.inside(dest, m.nodeId())).toList();
    }
    db.nodeState(org, node, parent, deleted);
    var after = graph(org);
    var spaces = changedGraphSpaces(before, after);
    require(
        after.roles.values().stream()
            .allMatch(
                r ->
                    r.parentRoleId() == null
                        || after.inside(r.nodeId(), after.role(r.parentRoleId()).nodeId())),
        409,
        "移动将破坏身份继承层级");
    require(
        managers.stream()
            .anyMatch(
                m ->
                    db.members(org).stream()
                        .allMatch(x -> permitsPersonChange(spaces, m, x.id(), before, after))),
        403,
        "节点变化超出管理范围或可授权限");
    preserveSelfContexts(org, own.id(), before, after);
    preserveManagers(org, after);
    audit(org, actor, "SET_NODE_STATE", node, "parent=" + parent + ",deleted=" + deleted);
  }

  public enum Directory {
    MEMBERS,
    NODES,
    ROLES
  }

  private void page(String after, int limit) {
    require(after != null && after.length() <= 36 && limit >= 1 && limit <= 100, 400, "分页参数无效");
  }

  public List<Organization> organizations(String actor, String after, int limit) {
    require(organization.authenticatedAccount(actor), 403, "账号无效");
    page(after, limit);
    return db.organizations(actor, after, limit);
  }

  public List<?> directory(String org, String actor, Directory directory, String after, int limit) {
    member(org, actor);
    page(after, limit);
    return switch (directory) {
      case MEMBERS -> db.memberPage(org, after, limit);
      case NODES -> db.nodePage(org, after, limit);
      case ROLES -> db.rolePage(org, after, limit);
    };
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

  /** 自退导致本层管理资格消失时，必须已有同节点接任者。 */
  private void preserveSelfContexts(
      String org, String member, PermissionGraph before, PermissionGraph after) {
    for (Role r : before.held(member))
      if (before.local(r.id(), Capability.LEVEL_MANAGE)
          && !after.allowed(member, r.nodeId(), Capability.LEVEL_MANAGE))
        require(hasManager(org, r.nodeId(), member, after), 409, "自退前需要同组接任管理");
  }

  private boolean hasManager(String org, String node, String excluded, PermissionGraph g) {
    return db.activeMembers(org).stream()
        .filter(m -> !m.id().equals(excluded))
        .anyMatch(m -> g.allowed(m.id(), node, Capability.LEVEL_MANAGE));
  }

  private void preserveManagers(String org, PermissionGraph g) {
    require(hasManager(org, db.rootNodeId(org), "", g), 409, "机构必须保留有效根管理");
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Map<String, Object> view(String org, String actor) {
    member(org, actor);
    return Map.of(
        "policyRevision",
        db.policyRevision(org),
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
        "affiliations",
        db.affiliations(org),
        "nodeMemberships",
        db.memberships(org));
  }

  @Transactional(readOnly = true)
  public List<Node> managementNodes(String org, String actor) {
    var member = member(org, actor);
    var graph = organization.graph(org, member.id());
    return graph.nodes.values().stream()
        .filter(node -> graph.allowed(member.id(), node.id(), Capability.LEVEL_MANAGE))
        .sorted(Comparator.comparing(Node::name).thenComparing(Node::id))
        .toList();
  }

  @Transactional(readOnly = true)
  public Map<String, Object> permissions(String org, String actor, String node, String space) {
    var m = member(org, actor);
    var g = organization.graph(org, m.id());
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
