package com.lazy.examsystem;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.lazy.examsystem.common.*;
import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.identity.service.PlatformEntitlements;
import com.lazy.examsystem.organization.service.OrganizationService;
import com.lazy.examsystem.organization.service.PlatformEntitlementService;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.Rows.*;
import com.lazy.examsystem.persistence.SpaceRows.*;
import com.lazy.examsystem.space.service.SpaceAccess;
import com.lazy.examsystem.space.service.SpaceService;
import java.time.LocalDateTime;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:spacetest;DB_CLOSE_DELAY=-1",
      "exam.bootstrap.login=",
      "exam.bootstrap.password="
    })
@AutoConfigureMockMvc
class SpaceIntegrationTest {
  @Autowired OrganizationService orgs;
  @Autowired PlatformEntitlements entitlements;
  @Autowired PlatformEntitlementService platformRights;
  @Autowired OrgMapper db;
  @Autowired SpaceMapper spaces;
  @Autowired SpaceService service;
  @Autowired SpaceAccess access;
  @Autowired JdbcTemplate sql;
  @Autowired PasswordEncoder encoder;
  @Autowired MockMvc mvc;
  String platform, admin, org, root, manager, space, person, personRole;

  @BeforeEach
  void setup() {
    platform = UUID.randomUUID().toString();
    db.insertAccount(
        new Account(platform, platform, encoder.encode("test-password-123"), true, true));
    admin = orgs.createAccount(platform, UUID.randomUUID().toString(), "test-password-123");
    var o = orgs.create(platform, "空间测试", admin);
    org = o.id();
    root = o.rootNodeId();
    manager = db.roles(org).getFirst().id();
    space = orgs.createSpace(org, admin, manager, "私有资料");
    person = orgs.createAccount(platform, UUID.randomUUID().toString(), "test-password-123");
    var member = orgs.addMember(org, admin, manager, person, "读者");
    var r = orgs.addRole(org, admin, manager, root, null, "普通身份");
    personRole = r.id();
    orgs.appointment(org, admin, manager, personRole, member.id(), true);
  }

  void level(int value) {
    orgs.configureSpace(org, admin, manager, personRole, space, value);
  }

  Space change(Status status, boolean publicRead) {
    Space s = spaces.space(org, space);
    return service.update(
        org, admin, space, s.revision(), s.name(), s.description(), status, publicRead);
  }

  String reference(String targetSpace, String type, String stage) {
    String resource = UUID.randomUUID().toString(), ref = UUID.randomUUID().toString();
    sql.update(
        "INSERT INTO resource(id,org_id,type,stage,available) VALUES(?,?,?,?,TRUE)",
        resource,
        org,
        type,
        stage);
    spaces.insertRef(new Ref(ref, org, targetSpace, null, resource));
    return ref;
  }

  @Autowired com.lazy.examsystem.space.persistence.RetirementMapper retirement;
  @Autowired org.springframework.transaction.support.TransactionTemplate tx;

  @Test
  void retireOnlyUnheldNonPermanentBodiesAfterGrace() {
    var sweep = new com.lazy.examsystem.space.service.ResourceRetirement(retirement, db, tx, 0);
    var released = reference(space, "ATTEMPT", "SPACE");
    var id = spaces.ref(org, released).resourceId();
    var keep = reference(space, "RESULT", "SPACE");
    var score = spaces.ref(org, keep).resourceId();
    service.removeRef(org, admin, space, released);
    service.removeRef(org, admin, space, keep);
    sweep.sweep();
    assertTrue(spaces.resource(org, id).available());
    sweep.sweep();
    assertFalse(spaces.resource(org, id).available());
    assertTrue(spaces.resource(org, score).available());
  }

  @Test
  @org.junit.jupiter.api.condition.EnabledIfSystemProperty(
      named = "exam.test.redis",
      matches = "true")
  void redisRuleCacheUsesCurrentVersionAndNeverCachesMemberships() {
    level(1);
    long revision = db.policyRevision(org);
    assertEquals(1, service.list(org, person, false, "", 20).items().size());
    var redis = redisTemplate.opsForValue();
    String topology = "exam:read:v1:authz:" + org + ":" + revision + ":nodes";
    String node = "exam:read:v1:authz:" + org + ":" + revision + ":node:" + root;
    assertNotNull(redis.get(topology));
    String rules = redis.get(node);
    assertNotNull(rules);
    assertFalse(rules.contains("memberId"));
    level(0);
    assertTrue(service.list(org, person, false, "", 20).items().isEmpty());
    assertNotNull(redis.get(node));
    level(1);
    assertEquals(1, service.list(org, person, false, "", 20).items().size());
    orgs.appointment(org, admin, manager, personRole, orgs.member(org, person).id(), false);
    assertTrue(service.list(org, person, false, "", 20).items().isEmpty());
  }

  @Autowired org.springframework.data.redis.core.StringRedisTemplate redisTemplate;

  @Test
  void privateListFiltersNoAccessAndListsReadable() {
    assertTrue(service.list(org, person, false, "", 20).items().isEmpty());
    assertThrows(DomainException.class, () -> service.read(org, person, space, false));
    level(1);
    var list = service.list(org, person, false, "", 20);
    assertEquals(1, list.items().size());
    assertEquals(1, list.items().getFirst().effectiveLevel());
  }

  @Test
  void readerCannotMaintainOrManage() {
    level(1);
    assertThrows(
        DomainException.class, () -> service.createDirectory(org, person, space, null, "拒绝"));
    assertThrows(
        DomainException.class,
        () -> service.update(org, person, space, 0, "越权", "", Status.ACTIVE, false));
    assertThrows(DomainException.class, () -> service.grants(org, person, space));
  }

  @Test
  void maintainerCanClassifyButCannotChangeSpace() {
    level(2);
    var d = service.createDirectory(org, person, space, null, "资料");
    assertEquals("重命名", service.renameDirectory(org, person, space, d.id(), 0, "重命名").name());
    assertThrows(
        DomainException.class,
        () -> service.update(org, person, space, 0, "越权", "", Status.ACTIVE, true));
    service.deleteDirectory(org, person, space, d.id(), 1);
    assertTrue(service.directories(org, person, space, false, 20, 0).isEmpty());
  }

  @Test
  void spaceManagementDoesNotGrantPersonnelManagement() {
    level(3);
    assertFalse((boolean) orgs.permissions(org, person, root, space).get("LEVEL_MANAGE"));
    service.update(org, person, space, 0, "有权修改", "说明", Status.ACTIVE, false);
    assertThrows(
        DomainException.class,
        () -> orgs.configureSpace(org, person, personRole, personRole, space, 1));
    assertFalse(service.grants(org, person, space).isEmpty());
  }

  @Test
  void externalReadRequiresLoginButDoesNotRequireOrganizationMembership() throws Exception {
    String outsider = orgs.createAccount(platform, UUID.randomUUID().toString(), "test-password-123");
    var login = httpBasic(db.account(outsider).loginKey(), "test-password-123");
    String path = "/api/public/organizations/" + org + "/spaces/" + space;
    mvc.perform(get(path).with(login)).andExpect(status().isNotFound());
    change(Status.ACTIVE, true);
    for (String suffix : List.of("", "/directories", "/references"))
      mvc.perform(get(path + suffix)).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/public/organizations")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/public/organizations").with(login))
        .andExpect(status().isOk()).andExpect(jsonPath("$.items[?(@.id == '" + org + "')]").isNotEmpty());
    mvc.perform(get(path).with(login)).andExpect(status().isOk()).andExpect(jsonPath("$.effectiveLevel").value(1));
    mvc.perform(get(path + "/directories").with(login)).andExpect(status().isOk());
    mvc.perform(get(path + "/references").with(login)).andExpect(status().isOk());
    mvc.perform(post("/api/organizations/" + org + "/spaces/" + space + "/directories")
        .with(login).contentType("application/json").content("{\"name\":\"无权写入\"}"))
        .andExpect(status().isForbidden());
    assertEquals(1, service.read(org, person, space, false).effectiveLevel());
    change(Status.ACTIVE, false);
    mvc.perform(get(path).with(login)).andExpect(status().isNotFound());
    mvc.perform(get("/api/public/organizations").with(login))
        .andExpect(jsonPath("$.items[?(@.id == '" + org + "')]").isEmpty());
  }

  @Test
  void vipAndOrganizationAiAreIndependentAndRespectResourceBoundaries() throws Exception {
    var login = httpBasic(db.account(person).loginKey(), "test-password-123");
    String accountPath = "/api/platform/accounts/" + person + "/vip";
    String self = "/api/me/platform-entitlements";
    String local = "/api/organizations/" + org + "/ai-access";
    assertEquals(PlatformEntitlements.Tier.GUEST, entitlements.access(null).tier());
    mvc.perform(get(self).with(login)).andExpect(status().isOk())
        .andExpect(jsonPath("$.tier").value("USER")).andExpect(jsonPath("$.platformAi").value(false));
    mvc.perform(get(accountPath).with(login)).andExpect(status().isForbidden());
    mvc.perform(get(local).with(login)).andExpect(jsonPath("$.allowed").value(false));
    String ref = reference(space, "QUESTION", "SPACE");
    String otherOrg = orgs.create(platform, "另一个机构", admin).id();
    orgs.addMember(otherOrg, admin, db.roles(otherOrg).getFirst().id(), person, "另一机构普通成员");
    orgs.configure(org, admin, manager, personRole, Capability.AI_USE, true);
    mvc.perform(get(local).with(login)).andExpect(jsonPath("$.organizationGrant").value(true))
        .andExpect(jsonPath("$.vipGrant").value(false)).andExpect(jsonPath("$.allowed").value(true));
    mvc.perform(get("/api/organizations/" + otherOrg + "/ai-access").with(login))
        .andExpect(jsonPath("$.allowed").value(false));
    assertThrows(DomainException.class, () -> entitlements.requirePlatformAi(person));
    assertThrows(DomainException.class, () -> entitlements.requireOrganizationReference(org, person, space, ref));
    level(1);
    assertEquals(ref, entitlements.requireOrganizationReference(org, person, space, ref).id());
    assertThrows(DomainException.class, () -> entitlements.requireOrganizationReference(otherOrg, person, space, ref));

    LocalDateTime now = entitlements.now();
    var scheduled = platformRights.grant(platform, person, 0, now.plusHours(1), now.plusHours(2));
    assertEquals(PlatformEntitlements.VipStatus.SCHEDULED, scheduled.status());
    assertFalse(entitlements.access(person).platformAi());
    var active = platformRights.grant(platform, person, scheduled.revision(), now.minusHours(1), now.plusHours(2));
    entitlements.requirePlatformAi(person);
    mvc.perform(get(self).with(login)).andExpect(jsonPath("$.tier").value("VIP"));
    mvc.perform(get("/api/organizations/" + otherOrg + "/ai-access").with(login))
        .andExpect(jsonPath("$.organizationGrant").value(false)).andExpect(jsonPath("$.allowed").value(true));
    level(0);
    assertThrows(DomainException.class, () -> entitlements.requireOrganizationReference(org, person, space, ref));

    var revoked = platformRights.revoke(platform, person, active.revision());
    assertEquals(PlatformEntitlements.VipStatus.REVOKED, revoked.status());
    assertFalse(entitlements.access(person).platformAi());
    assertTrue(entitlements.organizationAi(org, person).allowed());
    assertThrows(DomainException.class, () -> platformRights.revoke(platform, person, active.revision()));
    orgs.configure(org, admin, manager, personRole, Capability.AI_USE, false);
    assertFalse(entitlements.organizationAi(org, person).allowed());
    platformRights.grant(platform, person, revoked.revision(), now.minusHours(2), now.plusHours(2));
    sql.update("UPDATE account_vip SET expires_at=? WHERE account_id=?", now.minusHours(1), person);
    assertEquals(PlatformEntitlements.VipStatus.EXPIRED, platformRights.vip(platform, person).status());
    assertEquals(PlatformEntitlements.Tier.USER, entitlements.access(person).tier());
  }

  @Test
  void concurrentInitialVipGrantsRespectTheRevision() throws Exception {
    var now = entitlements.now();
    var gate = new java.util.concurrent.CyclicBarrier(2);
    java.util.concurrent.Callable<Integer> grant = () -> {
      gate.await(5, java.util.concurrent.TimeUnit.SECONDS);
      try {
        platformRights.grant(platform, person, 0, now.minusHours(1), now.plusHours(1));
        return 200;
      } catch (DomainException ex) {
        return ex.status();
      }
    };
    try (var workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      var first = workers.submit(grant);
      var second = workers.submit(grant);
      assertEquals(Set.of(200, 409), Set.of(first.get(), second.get()));
    }
    assertEquals(1, platformRights.vip(platform, person).revision());
  }

  @Test
  void disabledSpaceStopsContentButManagerCanRecover() {
    level(2);
    change(Status.DISABLED, true);
    assertEquals(0, orgs.permissions(org, person, root, space).get("spaceLevel"));
    assertThrows(
        DomainException.class, () -> service.directories(org, person, space, false, 20, 0));
    assertThrows(DomainException.class, () -> service.read(org, null, space, true));
    assertEquals(0, service.read(org, admin, space, false).effectiveLevel());
    assertThrows(
        DomainException.class, () -> service.createDirectory(org, admin, space, null, "停用禁止写入"));
    change(Status.ACTIVE, false);
    assertEquals(2, service.read(org, person, space, false).effectiveLevel());
  }

  @Test
  void staleSpaceRevisionDoesNotOverwriteOrAddAudit() {
    service.update(org, admin, space, 0, "新名称", "说明", Status.ACTIVE, false);
    int events = db.audits(org).size();
    assertThrows(
        DomainException.class,
        () -> service.update(org, admin, space, 0, "旧页面", "", Status.ACTIVE, true));
    assertEquals("新名称", spaces.space(org, space).name());
    assertEquals(events, db.audits(org).size());
  }

  @Test
  void directoryCannotCrossSpaceAndNonEmptyParentCannotBeDeleted() {
    String other = orgs.createSpace(org, admin, manager, "另一个空间");
    var parent = service.createDirectory(org, admin, space, null, "父目录");
    assertThrows(
        DomainException.class,
        () -> service.createDirectory(org, admin, other, parent.id(), "非法子目录"));
    var child = service.createDirectory(org, admin, space, parent.id(), "子目录");
    assertThrows(
        DomainException.class, () -> service.deleteDirectory(org, admin, space, parent.id(), 0));
    assertThrows(DomainException.class, () -> service.delete(org, admin, space, 0));
    service.deleteDirectory(org, admin, space, child.id(), 0);
    service.deleteDirectory(org, admin, space, parent.id(), 0);
    service.delete(org, admin, space, 0);
    assertThrows(DomainException.class, () -> service.read(org, admin, space, false));
  }

  @Test
  void sharingNeedsSourceManageAndTargetMaintainThenRemovalKeepsResource() {
    String target = orgs.createSpace(org, admin, manager, "目标");
    String source = reference(space, "QUESTION", "SPACE");
    level(1);
    orgs.configureSpace(org, admin, manager, personRole, target, 2);
    assertThrows(DomainException.class, () -> service.attach(org, person, target, source, null));
    level(3);
    orgs.configureSpace(org, admin, manager, personRole, target, 1);
    assertThrows(DomainException.class, () -> service.attach(org, person, target, source, null));
    orgs.configureSpace(org, admin, manager, personRole, target, 2);
    Ref added = service.attach(org, person, target, source, null);
    assertEquals(spaces.ref(org, source).resourceId(), added.resourceId());
    assertThrows(DomainException.class, () -> service.attach(org, person, target, source, null));
    service.removeRef(org, person, target, added.id());
    assertNotNull(spaces.resource(org, added.resourceId()));
    assertNotNull(spaces.ref(org, source));
  }

  @Test
  void businessHeldUnavailableAndForgedReferencesAreRejected() {
    level(3);
    String running = reference(space, "QUESTION", "BUSINESS"),
        available = reference(space, "QUESTION", "SPACE");
    assertThrows(
        DomainException.class, () -> access.requireReference(org, person, space, running, 1));
    String target = orgs.createSpace(org, admin, manager, "目标");
    assertThrows(
        DomainException.class, () -> access.requireReference(org, admin, target, available, 1));
    sql.update(
        "UPDATE resource SET available=FALSE WHERE id=?", spaces.ref(org, available).resourceId());
    assertThrows(
        DomainException.class, () -> access.requireReference(org, person, space, available, 1));
    assertTrue(service.refs(org, person, space, false, 20, 0).isEmpty());
  }

  @Test
  void referenceFiltersApplyBeforePagingAndCheckDirectoryScope() throws Exception {
    var parent = service.createDirectory(org, admin, space, null, "教材");
    var child = service.createDirectory(org, admin, space, parent.id(), "习题");
    String rootRef = reference(space, "QUESTION", "SPACE");
    String nestedRef = reference(space, "QUESTION", "SPACE");
    String first = reference(space, "QUESTION", "SPACE");
    String second = reference(space, "QUESTION", "SPACE");
    String snapshot = reference(space, "SNAPSHOT", "SPACE");
    for (String ref : List.of(first, second, snapshot))
      sql.update("UPDATE resource_ref SET directory_id=? WHERE id=?", parent.id(), ref);
    sql.update("UPDATE resource_ref SET directory_id=? WHERE id=?", child.id(), nestedRef);

    String route = "/api/organizations/" + org + "/spaces/" + space + "/references";
    var reader = httpBasic(db.account(person).loginKey(), "test-password-123");
    mvc.perform(get(route).with(reader).param("directoryId", parent.id()))
        .andExpect(status().isNotFound());
    level(1);
    mvc.perform(get(route).with(reader).param("directoryId", "root"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].id").value(rootRef));
    mvc.perform(
            get(route)
                .with(reader)
                .param("directoryId", parent.id())
                .param("type", "QUESTION")
                .param("limit", "1")
                .param("offset", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].id").value(Collections.max(List.of(first, second))));
    mvc.perform(get(route).with(reader).param("directoryId", parent.id()).param("type", "SNAPSHOT"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(snapshot));
    String other = orgs.createSpace(org, admin, manager, "其他空间");
    var outside = service.createDirectory(org, admin, other, null, "其他目录");
    mvc.perform(get(route).with(reader).param("directoryId", outside.id()))
        .andExpect(status().isNotFound());
  }

  @Test
  void privateResultsCannotBePublishedOrShared() {
    String r = reference(space, "RESULT", "SPACE");
    assertThrows(DomainException.class, () -> change(Status.ACTIVE, true));
    String target = orgs.createSpace(org, admin, manager, "目标");
    assertThrows(DomainException.class, () -> service.attach(org, admin, target, r, null));
    assertFalse(spaces.space(org, space).publicRead());
    assertThrows(DomainException.class, () -> service.delete(org, admin, space, 0));
  }

  @Test
  void crossOrganizationReferencesAreNotResolved() {
    String source = reference(space, "PAPER", "SPACE");
    String other = orgs.create(platform, "其他机构", admin).id();
    String otherRole = db.roles(other).getFirst().id();
    String otherSpace = orgs.createSpace(other, admin, otherRole, "其他空间");
    assertThrows(
        DomainException.class, () -> service.attach(other, admin, otherSpace, source, null));
    assertThrows(
        DomainException.class, () -> access.requireReference(other, admin, otherSpace, source, 1));
  }

  @Test
  void creatorHasNoPermanentBypassAfterLosingSpaceAccess() {
    level(3);
    orgs.configureSpace(org, admin, manager, manager, space, 0);
    assertThrows(DomainException.class, () -> service.read(org, admin, space, false));
    assertThrows(
        DomainException.class,
        () -> service.update(org, admin, space, 0, "无权修改", "", Status.ACTIVE, false));
    assertEquals(3, service.read(org, person, space, false).effectiveLevel());
  }

  @Test
  void paginationAndHttpValidation() throws Exception {
    level(1);
    var page = service.list(org, person, false, "", 1);
    assertEquals(1, page.items().size());
    assertNotNull(page.nextCursor());
    assertTrue(service.list(org, person, false, page.nextCursor(), 1).items().isEmpty());
    assertThrows(DomainException.class, () -> service.list(org, person, false, "", 1000));
    mvc.perform(
            put("/api/organizations/" + org + "/spaces/" + space)
                .with(httpBasic(db.account(admin).loginKey(), "test-password-123"))
                .contentType("application/json")
                .content(
                    "{\"name\":\"缺版本\",\"description\":\"\",\"status\":\"ACTIVE\",\"publicRead\":false}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void inheritedAndIndependentBranchesUseTheSameGate() {
    level(2);
    var child = orgs.addRole(org, admin, manager, root, personRole, "细分身份");
    orgs.configureSpace(org, admin, manager, child.id(), space, 0);
    String member = orgs.member(org, person).id();
    orgs.appointment(org, admin, manager, child.id(), member, true);
    assertThrows(DomainException.class, () -> service.read(org, person, space, false));
    var independent = orgs.addRole(org, admin, manager, root, null, "另一分支");
    orgs.configureSpace(org, admin, manager, independent.id(), space, 1);
    orgs.appointment(org, admin, manager, independent.id(), member, true);
    assertEquals(1, service.read(org, person, space, false).effectiveLevel());
    orgs.appointment(org, admin, manager, independent.id(), member, false);
    orgs.configureSpace(org, admin, manager, child.id(), space, null);
    assertEquals(2, service.read(org, person, space, false).effectiveLevel());
    level(1);
    assertEquals(1, service.read(org, person, space, false).effectiveLevel());
  }

  @Test
  void maximumDescriptionUpdatesDoNotOverflowAudit() {
    service.update(org, admin, space, 0, "资料", "甲".repeat(2000), Status.ACTIVE, false);
    service.update(org, admin, space, 1, "资料", "乙".repeat(2000), Status.ACTIVE, false);
    assertEquals("乙".repeat(2000), spaces.space(org, space).description());
  }
}
