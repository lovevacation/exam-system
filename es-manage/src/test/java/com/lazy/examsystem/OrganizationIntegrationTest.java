package com.lazy.examsystem;

import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.json.JsonCompareMode.STRICT;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.lazy.examsystem.common.*;
import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.organization.service.OrganizationService;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.Rows.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:orgtest;DB_CLOSE_DELAY=-1",
      "exam.bootstrap.login=",
      "exam.bootstrap.password="
    })
@AutoConfigureMockMvc
class OrganizationIntegrationTest {
  @Autowired JdbcTemplate sql;
  @Autowired OrganizationService service;
  @Autowired OrgMapper db;
  @Autowired SpaceMapper spaces;
  @Autowired com.fasterxml.jackson.databind.ObjectMapper json;
  @Autowired PasswordEncoder encoder;
  @Autowired MockMvc mvc;
  String platform, admin, org, root, role, member;

  @BeforeEach
  void init() {
    platform = UUID.randomUUID().toString();
    db.insertAccount(
        new Account(platform, platform, encoder.encode("test-password-123"), true, true));
    admin = service.createAccount(platform, UUID.randomUUID().toString(), "test-password-123");
    var o = service.create(platform, "测试机构", admin);
    org = o.id();
    root = o.rootNodeId();
    role = db.roles(org).getFirst().id();
    member = db.members(org).getFirst().id();
  }

  @Test
  void mutationTraceAppearsInAuditAndOnlyPlatformAdminsCanListAcrossOrganizations() throws Exception {
    var auth = httpBasic(platform, "test-password-123");
    var path = "/api/platform/audit-events";
    String login = UUID.randomUUID().toString();
    var response = mvc.perform(post("/api/platform/accounts").with(auth)
            .header("X-Request-Id", "invalid-request-id")
            .contentType("application/json")
            .content(json.writeValueAsString(Map.of("login", login, "password", "test-password-123"))))
        .andExpect(status().isOk()).andReturn().getResponse();
    var trace = response.getHeader("X-Request-Id");
    assertNotNull(trace);
    assertEquals(trace, UUID.fromString(trace).toString());
    mvc.perform(get(path).with(auth))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.requestId == '%s')].action".formatted(trace))
            .value(contains("CREATE_ACCOUNT")));
    mvc.perform(get(path).with(httpBasic(db.account(admin).loginKey(), "test-password-123")))
        .andExpect(status().isForbidden());
    mvc.perform(get(path)).andExpect(status().isUnauthorized())
        .andExpect(header().exists("X-Request-Id"));
  }

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void invalidQueryValueStaysOutOfLogs(CapturedOutput output) throws Exception {
    var marker = "invalid-pagination-" + UUID.randomUUID();
    mvc.perform(get("/api/platform/audit-events").with(httpBasic(platform, "test-password-123"))
            .param("limit", marker))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("请求字段不合法"));
    assertFalse(output.getAll().contains(marker));
  }

  @Test
  @Transactional
  void auditCursorSurvivesInsertAndOrdersSameSecondEvents() throws Exception {
    // 固定到同一秒，测试平台与机构各自已有的编号排序。
    var time = "2035-01-01 12:00:00";
    for (var id : List.of("audit-a", "audit-b", "audit-c")) {
      sql.update("INSERT INTO audit_event(id,org_id,actor_account_id,action,target_id,detail,occurred_at)"
          + " VALUES(?,?,?,'CURSOR',?,'',?)", id, org, admin, org, time);
    }
    var orgPath = "/api/organizations/" + org + "/audit-events";
    var platformPath = "/api/platform/audit-events";
    var platformAuth = httpBasic(platform, "test-password-123");
    var orgAuth = httpBasic(db.account(admin).loginKey(), "test-password-123");
    var platformRow = json.readTree(mvc.perform(get(platformPath).with(platformAuth).param("limit", "1"))
        .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()).get(0);
    var orgRow = json.readTree(mvc.perform(get(orgPath).with(orgAuth).param("actorRole", role)
            .param("limit", "1")).andExpect(status().isOk())
        .andReturn().getResponse().getContentAsByteArray()).get(0);
    assertEquals("audit-c", platformRow.get("id").asText());
    assertEquals("audit-a", orgRow.get("id").asText());
    sql.update("INSERT INTO platform_audit_event(id,actor_account_id,action,target_id,occurred_at)"
        + " VALUES('audit-new',?,'CURSOR',?,'2035-01-02 00:00:00')", platform, org);
    sql.update("INSERT INTO audit_event(id,org_id,actor_account_id,action,target_id,detail,occurred_at)"
        + " VALUES('audit-org-new',?,?,'CURSOR',?,'','2035-01-02 00:00:00')", org, admin, org);
    mvc.perform(get(platformPath).with(platformAuth).param("limit", "1")
            .param("beforeAt", platformRow.get("occurredAt").asText()).param("beforeId", "audit-c"))
        .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value("audit-b"));
    mvc.perform(get(orgPath).with(orgAuth).param("actorRole", role).param("action", "CURSOR")
            .param("limit", "1").param("beforeAt", orgRow.get("occurredAt").asText()).param("beforeId", "audit-a"))
        .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value("audit-b"));
    mvc.perform(get(platformPath).with(platformAuth).param("beforeId", "audit-c"))
        .andExpect(status().isBadRequest());
    mvc.perform(get(platformPath).with(platformAuth).param("beforeId", "audit-c")
            .param("beforeAt", platformRow.get("occurredAt").asText()).param("offset", "1"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void orgCreateReceiptReplaysAndRejectsDivergentPayload() throws Exception {
    var auth = httpBasic(db.account(admin).loginKey(), "test-password-123");
    String path = "/api/organizations/" + org + "/nodes",
        payload =
            "{\"name\":\"a\",\"contextNodeId\":\"" + root + "\",\"parentId\":\"" + root + "\"}";
    var rev = db.lock(org).policyRevision();
    for (int i = 0; i < 2; i++)
      mvc.perform(
              post(path)
                  .with(auth)
                  .header("X-Policy-Revision", rev)
                  .header("Idempotency-Key", "same")
                  .contentType("application/json")
                  .content(payload))
          .andExpect(status().isOk());
    assertEquals(2, db.nodes(org).size());
    mvc.perform(
            post(path)
                .with(auth)
                .header("Idempotency-Key", "same")
                .contentType("application/json")
                .content(payload.replace("\"a\"", "\"b\"")))
        .andExpect(status().isConflict());
    mvc.perform(
            post(path)
                .with(auth)
                .header("X-Policy-Revision", rev)
                .contentType("application/json")
                .content(payload))
        .andExpect(status().isConflict());
    mvc.perform(get("/api/me/organizations").with(auth))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(org));
  }

  @Test
  void templatesAreAtomicAndIdempotentAndCannotExceedTheSelectedScope() throws Exception {
    var auth = httpBasic(db.account(admin).loginKey(), "test-password-123");
    String path = "/api/organizations/" + org + "/configuration-templates";
    String suffix = " · 学习资料";
    service.createSpace(org, admin, role, "冲突分支" + suffix);
    int previousSpaceCount = spaces.page(org, "", 100).size();
    long revision = db.lock(org).policyRevision();

    mvc.perform(get(path).with(auth).param("contextNodeId", root))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].plan.id").value("school"))
        .andExpect(jsonPath("$[0].allowed").value(true));
    mvc.perform(get(path).param("contextNodeId", root)).andExpect(status().isUnauthorized());
    mvc.perform(
            post(path)
                .with(auth)
                .header("Idempotency-Key", "collision")
                .contentType("application/json")
                .content(
                    json.writeValueAsString(
                        Map.of(
                            "contextNodeId",
                            root,
                            "templateId",
                            "school",
                            "branchName",
                            "冲突分支",
                            "includeSpaces",
                            true,
                            "revision",
                            revision))))
        .andExpect(status().isConflict());
    assertEquals(previousSpaceCount, spaces.page(org, "", 100).size());
    assertEquals(revision, db.lock(org).policyRevision());

    String school =
        json.writeValueAsString(
            Map.of(
                "contextNodeId",
                root,
                "templateId",
                "school",
                "branchName",
                "新校区",
                "includeSpaces",
                true,
                "revision",
                revision));
    for (int i = 0; i < 2; i++) {
      mvc.perform(
              post(path)
                  .with(auth)
                  .header("Idempotency-Key", "school")
                  .contentType("application/json")
                  .content(school))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.spaces").value(3));
    }
    mvc.perform(
            post(path)
                .with(auth)
                .header("Idempotency-Key", "stale")
                .contentType("application/json")
                .content(school.replace("新校区", "旧修订校区")))
        .andExpect(status().isConflict());
    assertEquals(5, db.nodes(org).size());
    assertEquals(previousSpaceCount + 3, spaces.page(org, "", 100).size());
    assertEquals(1, db.assignments(org).size());
    var graph = service.graph(org);
    var classNode =
        db.nodes(org).stream().filter(node -> node.name().equals("一班")).findFirst().orElseThrow();
    var student =
        db.roles(org).stream()
            .filter(r -> r.nodeId().equals(classNode.id()) && r.name().equals("学生"))
            .findFirst()
            .orElseThrow();
    assertTrue(graph.capability(student.id(), Capability.SELF_LEARN));
    assertFalse(graph.capability(student.id(), Capability.EXAM_ORGANIZE));
    var archive =
        spaces.page(org, "", 100).stream()
            .filter(row -> row.name().equals("新校区 · 正式成绩归档"))
            .findFirst()
            .orElseThrow();
    assertFalse(archive.publicRead());
    assertEquals(0, graph.level(student.id(), archive.id()));
    var classOrganizer =
        db.roles(org).stream()
            .filter(r -> r.nodeId().equals(classNode.id()) && r.name().equals("考试组织者"))
            .findFirst()
            .orElseThrow();
    assertEquals(0, graph.level(classOrganizer.id(), archive.id()));
    var gradeOrganizer =
        db.roles(org).stream()
            .filter(r -> r.nodeId().equals(classNode.parentId()) && r.name().equals("考试组织者"))
            .findFirst()
            .orElseThrow();
    assertEquals(2, graph.level(gradeOrganizer.id(), archive.id()));

    var manager =
        db.roles(org).stream()
            .filter(r -> r.nodeId().equals(classNode.id()) && r.name().equals("层级管理员"))
            .findFirst()
            .orElseThrow();
    String account =
        service.createAccount(platform, UUID.randomUUID().toString(), "test-password-123");
    var person = service.addMember(org, admin, role, account, "班级管理员");
    assertFalse(graph.capability(manager.id(), Capability.GRADE));
    service.appointment(org, admin, role, manager.id(), person.id(), true);
    var delegated = httpBasic(db.account(account).loginKey(), "test-password-123");
    mvc.perform(get(path).with(delegated).param("contextNodeId", classNode.id()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].allowed").value(false));
    mvc.perform(get(path).with(delegated).param("contextNodeId", root))
        .andExpect(status().isForbidden());
    mvc.perform(
            post(path)
                .with(delegated)
                .header("Idempotency-Key", "delegated")
                .contentType("application/json")
                .content(
                    json.writeValueAsString(
                        Map.of(
                            "contextNodeId",
                            classNode.id(),
                            "templateId",
                            "organizer",
                            "revision",
                            db.lock(org).policyRevision()))))
        .andExpect(status().isForbidden());
    assertEquals(5, db.nodes(org).size());
  }

  @Test
  void gradingTemplatesLetClassManagersAppointLocalGraders() throws Exception {
    var auth = httpBasic(db.account(admin).loginKey(), "test-password-123");
    String path = "/api/organizations/" + org + "/configuration-templates";
    for (String template :
        List.of("school-local-grading", "training-local-grading", "grading-manager")) {
      mvc.perform(
              post(path)
                  .with(auth)
                  .header("Idempotency-Key", template)
                  .contentType("application/json")
                  .content(
                      json.writeValueAsString(
                          Map.of(
                              "contextNodeId",
                              root,
                              "templateId",
                              template,
                              "revision",
                              db.lock(org).policyRevision()))))
          .andExpect(status().isOk());
    }

    var configured = db.roles(org).stream().filter(r -> r.name().equals("层级管理员（可授阅卷权）")).toList();
    var nodes = service.graph(org).nodes;
    assertEquals(
        Set.of("一班", "二班", "培训班", "测试机构"),
        configured.stream()
            .map(r -> nodes.get(r.nodeId()).name())
            .collect(java.util.stream.Collectors.toSet()));
    var local =
        configured.stream()
            .filter(r -> nodes.get(r.nodeId()).name().equals("一班"))
            .findFirst()
            .orElseThrow();
    var localAccount = service.createAccount(platform, "local-" + org, "test-password-123");
    var localMember = service.addMember(org, admin, role, localAccount, "班级管理员");
    service.appointment(org, admin, role, local.id(), localMember.id(), true);
    var graderAccount = service.createAccount(platform, "grader-" + org, "test-password-123");
    var grader = service.addMember(org, admin, role, graderAccount, "阅卷人");
    var scope = new OrganizationService.ManagementContext(local.nodeId(), null);
    var helper = service.addRole(org, localAccount, scope, local.nodeId(), null, "本班阅卷人");
    service.configure(org, localAccount, scope, helper.id(), Capability.GRADE, true);
    service.appointment(org, localAccount, scope, helper.id(), grader.id(), true);
    assertEquals(true, service.permissions(org, graderAccount, local.nodeId(), null).get("GRADE"));
    assertEquals(
        false, service.permissions(org, localAccount, local.nodeId(), null).get("EXAM_ORGANIZE"));

    var sibling =
        configured.stream()
            .filter(r -> nodes.get(r.nodeId()).name().equals("二班"))
            .findFirst()
            .orElseThrow();
    assertEquals(
        403,
        assertThrows(
                DomainException.class,
                () ->
                    service.configure(
                        org, localAccount, scope, sibling.id(), Capability.GRADE, true))
            .status());
  }

  @Test
  void categoriesAndLifecycleRespectContextAndRetainPersonId() {
    var ctx = new OrganizationService.ManagementContext(root, null);
    var child = service.addNode(org, admin, role, root, "下级").id();
    String account =
        service.createAccount(platform, UUID.randomUUID().toString(), "test-password-123");
    String person = service.addMember(org, admin, role, account, "成员").id();
    for (var c : List.of(OrgMapper.Category.STAFF, OrgMapper.Category.STUDENT))
      service.affiliation(org, admin, ctx, child, person, c, true);
    service.affiliation(org, admin, ctx, child, person, OrgMapper.Category.STAFF, false);
    assertTrue(service.graph(org).inPopulation(person, child));
    service.affiliation(org, admin, ctx, child, person, OrgMapper.Category.STUDENT, false);
    assertFalse(service.graph(org).inPopulation(person, child));
    assertThrows(
        DomainException.class,
        () ->
            service.memberState(
                org,
                admin,
                ctx,
                member,
                OrganizationService.MemberAction.UNBIND,
                db.lock(org).policyRevision()));
    service.memberState(
        org,
        admin,
        ctx,
        person,
        OrganizationService.MemberAction.UNBIND,
        db.lock(org).policyRevision());
    assertNull(
        db.members(org).stream()
            .filter(m -> m.id().equals(person))
            .findFirst()
            .orElseThrow()
            .accountId());
    assertThrows(DomainException.class, () -> service.member(org, account));
    assertThrows(DomainException.class, () -> service.claimPreviousBinding(org, admin, person));
    service.claimPreviousBinding(org, account, person);
    assertThrows(DomainException.class, () -> service.member(org, account));
    service.memberState(
        org,
        admin,
        ctx,
        person,
        OrganizationService.MemberAction.ENABLE,
        db.lock(org).policyRevision());
    assertEquals(person, service.member(org, account).id());
    var r = service.addRole(org, admin, role, child, null, "身份").id();
    var rev = db.lock(org).policyRevision();
    service.roleState(org, admin, ctx, r, null, false, false, rev);
    assertThrows(
        DomainException.class, () -> service.roleState(org, admin, ctx, r, null, true, false, rev));
    assertThrows(
        DomainException.class,
        () -> service.nodeState(org, admin, ctx, child, null, true, db.lock(org).policyRevision()));
    service.roleState(org, admin, ctx, r, null, false, true, db.lock(org).policyRevision());
    service.nodeState(org, admin, ctx, child, null, true, db.lock(org).policyRevision());
    assertFalse(service.graph(org).nodes.containsKey(child));
  }

  @Test
  void selectedYearManagesChildAppointmentsWithOneQualifiedIdentity() throws Exception {
    String year = service.addNode(org, admin, role, root, "2024级").id();
    String child = service.addNode(org, admin, role, year, "一班").id();
    String other = service.addNode(org, admin, role, root, "2023级").id();
    String first = service.addRole(org, admin, role, year, null, "教务甲").id();
    String second = service.addRole(org, admin, role, year, null, "教务乙").id();
    for (String manager : List.of(first, second)) {
      service.configure(org, admin, role, manager, Capability.LEVEL_MANAGE, true);
      service.appointment(org, admin, role, manager, member, true);
    }
    service.configure(org, admin, role, first, Capability.GRADE, true);
    service.configure(org, admin, role, second, Capability.SELF_LEARN, true);
    String target = service.addRole(org, admin, role, child, null, "老师").id();
    String sibling = service.addRole(org, admin, role, other, null, "老师").id();
    service.configure(org, admin, role, target, Capability.GRADE, true);
    service.configure(org, admin, role, target, Capability.SELF_LEARN, true);
    String person =
        service.createAccount(platform, UUID.randomUUID().toString(), "test-password-123");
    String recipient = service.addMember(org, admin, role, person, "张老师").id();
    String path = "/api/organizations/" + org + "/roles/{target}/members/" + recipient;
    var auth = httpBasic(db.account(admin).loginKey(), "test-password-123");
    String body = "{\"contextNodeId\":\"" + year + "\",\"assigned\":true}";
    mvc.perform(put(path, target).with(auth).contentType("application/json").content(body))
        .andExpect(status().isForbidden());
    assertFalse(service.graph(org).explicitlyAssigned(recipient, target));
    service.configure(org, admin, role, second, Capability.GRADE, true);
    mvc.perform(put(path, target).with(auth).contentType("application/json").content(body))
        .andExpect(status().isOk());
    assertTrue(service.graph(org).explicitlyAssigned(recipient, target));
    mvc.perform(put(path, sibling).with(auth).contentType("application/json").content(body))
        .andExpect(status().isForbidden());
  }

  @Test
  void auditPaginationReadsPastDefaultWindow() throws Exception {
    for (int i = 0; i < 102; i++) {
      db.audit(UUID.randomUUID().toString(), org, admin, "TEST", org, "event " + i);
    }
    var firstPage = db.audits(org);
    var secondPage = service.audits(org, admin, role, 1, 100);
    assertFalse(firstPage.contains(secondPage.getFirst()));
    String url = "/api/organizations/" + org + "/audit-events";
    var credentials = httpBasic(db.account(admin).loginKey(), "test-password-123");
    mvc.perform(get(url).with(credentials).param("actorRole", role))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(100));
    mvc.perform(
            get(url)
                .with(credentials)
                .param("actorRole", role)
                .param("limit", "1")
                .param("offset", "100"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].id").value(secondPage.getFirst().id()));
    mvc.perform(get(url).with(credentials).param("actorRole", role).param("limit", "101"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void initializationAndRealAuthentication() throws Exception {
    assertTrue((boolean) service.permissions(org, admin, root, null).get("LEVEL_MANAGE"));
    mvc.perform(get("/api/organizations/" + org)).andExpect(status().isUnauthorized());
    mvc.perform(
            get("/api/organizations/" + org)
                .with(httpBasic(db.account(admin).loginKey(), "test-password-123")))
        .andExpect(status().isOk());
    mvc.perform(
            post("/api/platform/accounts")
                .with(httpBasic(db.account(admin).loginKey(), "test-password-123"))
                .contentType("application/json")
                .content("{\"login\":\"forbidden\",\"password\":\"test-password-123\"}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void onlyPlatformAdminCanIdentifyAnActiveAccountByLogin() throws Exception {
    String lookup = "/api/platform/accounts";
    String login = db.account(admin).loginKey();
    var platformAuth = httpBasic(platform, "test-password-123");
    var orgAuth = httpBasic(login, "test-password-123");
    mvc.perform(get(lookup).param("login", login)).andExpect(status().isUnauthorized());
    mvc.perform(get(lookup).param("login", login).with(orgAuth)).andExpect(status().isForbidden());
    mvc.perform(get(lookup).param("login", login).with(platformAuth))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(
            content()
                .json(
                    new com.fasterxml.jackson.databind.ObjectMapper()
                        .writeValueAsString(Map.of("id", admin, "login", login)),
                    STRICT));
    mvc.perform(get(lookup).param("login", login.substring(0, 8)).with(platformAuth))
        .andExpect(status().isNotFound());
    db.insertAccount(
        new Account(UUID.randomUUID().toString(), "inactive-" + login, "unused", false, false));
    mvc.perform(get(lookup).param("login", "inactive-" + login).with(platformAuth))
        .andExpect(status().isNotFound());
    mvc.perform(get(lookup).param("login", " ").with(platformAuth))
        .andExpect(status().isBadRequest());
    mvc.perform(get("/api/me/platform-access").with(orgAuth))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.login").value(login));
  }

  @Test
  void managementEntryAndMemberBindingUseCurrentInstitutionAuthority() throws Exception {
    String base = "/api/organizations/" + org;
    var managerAuth = httpBasic(db.account(admin).loginKey(), "test-password-123");
    String login = "new+" + UUID.randomUUID();
    String newAccount = service.createAccount(platform, login, "test-password-123");
    var body =
        """
        {"contextNodeId":"%s","name":"现有账号","login":"%s"}
        """
            .formatted(root, login);
    mvc.perform(get(base + "/management-nodes").with(managerAuth))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(root));
    mvc.perform(
            post(base + "/members/by-login")
                .with(managerAuth)
                .contentType("application/json")
                .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accountId").value(newAccount));
    var memberAuth = httpBasic(login, "test-password-123");
    mvc.perform(get(base + "/management-nodes").with(memberAuth))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));
    mvc.perform(
            post(base + "/members/by-login")
                .with(memberAuth)
                .contentType("application/json")
                .content(body.replace(login, "unknown")))
        .andExpect(status().isForbidden());
    mvc.perform(
            post(base + "/members/by-login")
                .with(managerAuth)
                .contentType("application/json")
                .content(body.replace(login, "unknown")))
        .andExpect(status().isNotFound());
  }

  @Test
  void anonymousPlatformResourcesDependOnCurrentPublication() throws Exception {
    var platformAuth = httpBasic(platform, "test-password-123");
    var orgAuth = httpBasic(db.account(admin).loginKey(), "test-password-123");
    String manage = "/api/platform/resources", publicPath = "/api/public/platform/resources";
    mvc.perform(get("/api/me/platform-access").with(platformAuth))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.platformAdmin").value(true));
    mvc.perform(get("/api/me/platform-access").with(orgAuth))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.platformAdmin").value(false));
    mvc.perform(get(manage)).andExpect(status().isUnauthorized());
    mvc.perform(get(manage).with(orgAuth)).andExpect(status().isForbidden());
    var metadata =
        new org.springframework.mock.web.MockMultipartFile(
            "metadata",
            "",
            "application/json",
            """
            {"title":"公开说明","description":"考生资料"}
            """
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    var file =
        new org.springframework.mock.web.MockMultipartFile(
            "file", "说明.txt", "text/plain", new byte[] {65, 66});
    mvc.perform(multipart(manage).file(metadata).file(file).with(orgAuth))
        .andExpect(status().isForbidden());
    String response =
        mvc.perform(multipart(manage).file(metadata).file(file).with(platformAuth))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.published").value(false))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String resourceId =
        new com.fasterxml.jackson.databind.ObjectMapper().readTree(response).get("id").asText();
    String detail = publicPath + "/" + resourceId, attachment = detail + "/attachment";
    String visibility = manage + "/" + resourceId + "/visibility";
    mvc.perform(get(manage).with(platformAuth))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(resourceId));
    mvc.perform(get(publicPath))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));
    mvc.perform(get(detail)).andExpect(status().isNotFound());
    mvc.perform(get(attachment)).andExpect(status().isNotFound());
    mvc.perform(
            put(visibility)
                .with(orgAuth)
                .contentType("application/json")
                .content("{\"published\":true}"))
        .andExpect(status().isForbidden());
    mvc.perform(
            put(visibility)
                .with(platformAuth)
                .contentType("application/json")
                .content("{\"published\":true}"))
        .andExpect(status().isNoContent());
    mvc.perform(get(publicPath))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(resourceId));
    mvc.perform(get(detail))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("公开说明"));
    mvc.perform(get(attachment))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(header().string("X-Content-Type-Options", "nosniff"))
        .andExpect(content().bytes(new byte[] {65, 66}));
    mvc.perform(
            put(visibility)
                .with(platformAuth)
                .contentType("application/json")
                .content("{\"published\":false}"))
        .andExpect(status().isNoContent());
    mvc.perform(get(publicPath))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));
    mvc.perform(get(detail)).andExpect(status().isNotFound());
    mvc.perform(get(attachment)).andExpect(status().isNotFound());
  }

  @Test
  void finalManagerRemovalRollsBack() {
    assertThrows(
        DomainException.class, () -> service.appointment(org, admin, role, role, member, false));
    assertTrue(service.graph(org).allowed(member, root, Capability.LEVEL_MANAGE));
    assertThrows(
        DomainException.class,
        () -> service.configure(org, admin, role, role, Capability.LEVEL_MANAGE, false));
    assertTrue(service.graph(org).allowed(member, root, Capability.LEVEL_MANAGE));
  }

  @Test
  void peerSuccessionAllowsExit() {
    String a = service.createAccount(platform, UUID.randomUUID().toString(), "test-password-123");
    var m = service.addMember(org, admin, role, a, "接任者");
    service.appointment(org, admin, role, role, m.id(), true);
    service.appointment(org, admin, role, role, member, false);
    assertTrue(service.graph(org).allowed(m.id(), root, Capability.LEVEL_MANAGE));
    assertFalse(service.graph(org).allowed(member, root, Capability.LEVEL_MANAGE));
  }

  @Test
  void explicitGrantSurvivesGrantorLoss() {
    var r = service.addRole(org, admin, role, root, null, "教师");
    service.configure(org, admin, role, r.id(), Capability.GRADE, true);
    service.configure(org, admin, role, role, Capability.GRADE, false);
    assertTrue(service.graph(org).capability(r.id(), Capability.GRADE));
    assertThrows(
        DomainException.class,
        () -> service.configure(org, admin, role, r.id(), Capability.GRADE, false));
  }

  @Test
  void liveInheritanceAndLocalOverride() {
    var parent = service.addRole(org, admin, role, root, null, "教师");
    service.configure(org, admin, role, parent.id(), Capability.GRADE, true);
    var n = service.addNode(org, admin, role, root, "一班");
    var child = service.addRole(org, admin, role, n.id(), parent.id(), "班教师");
    assertTrue(service.graph(org).capability(child.id(), Capability.GRADE));
    service.configure(org, admin, role, child.id(), Capability.GRADE, false);
    assertFalse(service.graph(org).capability(child.id(), Capability.GRADE));
    service.configure(org, admin, role, child.id(), Capability.GRADE, null);
    assertTrue(service.graph(org).capability(child.id(), Capability.GRADE));
    assertFalse(service.graph(org).capability(child.id(), Capability.LEVEL_MANAGE));
  }

  @Test
  void ancestorMembershipCannotBypassOverrideButIndependentBranchCan() {
    var parent = service.addRole(org, admin, role, root, null, "教师");
    service.configure(org, admin, role, parent.id(), Capability.GRADE, true);
    var child = service.addRole(org, admin, role, root, parent.id(), "教师子类");
    service.configure(org, admin, role, child.id(), Capability.GRADE, false);
    String a = service.createAccount(platform, UUID.randomUUID().toString(), "test-password-123");
    var m = service.addMember(org, admin, role, a, "老师");
    service.appointment(org, admin, role, parent.id(), m.id(), true);
    service.appointment(org, admin, role, child.id(), m.id(), true);
    assertFalse(service.graph(org).allowed(m.id(), root, Capability.GRADE));
    var other = service.addRole(org, admin, role, root, null, "独立阅卷");
    service.configure(org, admin, role, other.id(), Capability.GRADE, true);
    service.appointment(org, admin, role, other.id(), m.id(), true);
    assertTrue(service.graph(org).allowed(m.id(), root, Capability.GRADE));
  }

  @Test
  void crossOrganizationAndSiblingTargetsRejected() {
    String other = service.create(platform, "其他机构", admin).id();
    assertThrows(
        DomainException.class,
        () -> service.addNode(other, admin, role, db.nodes(other).getFirst().id(), "非法"));
    var one = service.addNode(org, admin, role, root, "一班");
    var two = service.addNode(org, admin, role, root, "二班");
    var local = service.addRole(org, admin, role, one.id(), null, "班管理");
    service.configure(org, admin, role, local.id(), Capability.LEVEL_MANAGE, true);
    service.appointment(org, admin, role, local.id(), member, true);
    assertThrows(
        DomainException.class, () -> service.addNode(org, admin, local.id(), two.id(), "越界"));
  }

  @Test
  void spaceUnionAndOverride() {
    String s = service.createSpace(org, admin, role, "题库");
    var p = service.addRole(org, admin, role, root, null, "资源身份");
    service.configureSpace(org, admin, role, p.id(), s, 2);
    var c = service.addRole(org, admin, role, root, p.id(), "细分");
    service.configureSpace(org, admin, role, c.id(), s, 0);
    assertEquals(0, service.graph(org).level(c.id(), s));
    service.configureSpace(org, admin, role, c.id(), s, null);
    assertEquals(2, service.graph(org).level(c.id(), s));
  }

  @Test
  void concurrentResignationsLeaveOneManager() throws Exception {
    String a = service.createAccount(platform, UUID.randomUUID().toString(), "test-password-123");
    var m = service.addMember(org, admin, role, a, "接任者");
    service.appointment(org, admin, role, role, m.id(), true);
    var gate = new java.util.concurrent.CountDownLatch(1);
    try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      var first =
          pool.submit(
              () -> {
                gate.await();
                try {
                  service.appointment(org, admin, role, role, member, false);
                  return true;
                } catch (DomainException e) {
                  return false;
                }
              });
      var second =
          pool.submit(
              () -> {
                gate.await();
                try {
                  service.appointment(org, a, role, role, m.id(), false);
                  return true;
                } catch (DomainException e) {
                  return false;
                }
              });
      gate.countDown();
      assertNotEquals(first.get(), second.get());
    }
    long remaining =
        List.of(member, m.id()).stream()
            .filter(x -> service.graph(org).allowed(x, root, Capability.LEVEL_MANAGE))
            .count();
    assertEquals(1, remaining);
  }
}
