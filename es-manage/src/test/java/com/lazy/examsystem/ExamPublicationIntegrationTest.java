package com.lazy.examsystem;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lazy.examsystem.common.*;
import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.common.permission.PeopleSelector.Coordinate;
import com.lazy.examsystem.exam.model.ExamModel;
import com.lazy.examsystem.exam.model.ExamModel.*;
import com.lazy.examsystem.exam.persistence.ExamMapper;
import com.lazy.examsystem.exam.service.ExamService;
import com.lazy.examsystem.organization.service.OrganizationService;
import com.lazy.examsystem.paper.model.PaperModel.*;
import com.lazy.examsystem.paper.model.PaperSnapshotModel.*;
import com.lazy.examsystem.paper.service.PaperService;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.Rows.*;
import com.lazy.examsystem.question.model.QuestionContent;
import com.lazy.examsystem.question.model.QuestionContent.Type;
import com.lazy.examsystem.question.service.QuestionService;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:examspub;DB_CLOSE_DELAY=-1",
      "exam.bootstrap.login=",
      "exam.bootstrap.password="
    })
@AutoConfigureMockMvc
class ExamPublicationIntegrationTest {
  @Autowired ExamService exams;
  @Autowired PaperService papers;
  @Autowired QuestionService questions;
  @Autowired OrganizationService orgs;
  @Autowired OrgMapper db;
  @Autowired ExamMapper edb;
  @Autowired ObjectMapper json;
  @Autowired PasswordEncoder encoder;
  @Autowired JdbcTemplate sql;
  @Autowired MockMvc mvc;
  @Autowired TransactionTemplate transaction;
  String platform,
      admin,
      org,
      root,
      manager,
      space,
      grade,
      clazz,
      sibling,
      students,
      classStudents,
      paper,
      snapshot,
      studentAccount,
      student;

  String id() {
    return UUID.randomUUID().toString();
  }

  @BeforeEach
  void setup() throws Exception {
    platform = id();
    db.insertAccount(
        new Account(platform, platform, encoder.encode("test-password-123"), true, true));
    admin = orgs.createAccount(platform, id(), "test-password-123");
    var o = orgs.create(platform, "考试测试", admin);
    org = o.id();
    root = o.rootNodeId();
    manager = db.roles(org).getFirst().id();
    grade = orgs.addNode(org, admin, manager, root, "年级").id();
    clazz = orgs.addNode(org, admin, manager, grade, "一班").id();
    sibling = orgs.addNode(org, admin, manager, grade, "二班").id();
    // The root manager has no implicit grade/class EXAM_ORGANIZE context.
    var adminMember = orgs.member(org, admin).id();
    for (String node : List.of(grade, clazz, sibling)) {
      var role = orgs.addRole(org, admin, manager, node, null, "教务");
      orgs.configure(org, admin, manager, role.id(), Capability.EXAM_ORGANIZE, true);
      orgs.appointment(org, admin, manager, role.id(), adminMember, true);
    }
    students = orgs.addRole(org, admin, manager, grade, null, "学生").id();
    classStudents = orgs.addRole(org, admin, manager, clazz, students, "学生").id();
    studentAccount = orgs.createAccount(platform, id(), "test-password-123");
    student = orgs.addMember(org, admin, manager, studentAccount, "甲同学").id();
    orgs.appointment(org, admin, manager, students, student, true);
    orgs.nodeMembership(org, admin, manager, clazz, student, true);
    space = orgs.createSpace(org, admin, manager, "题源");
    var q = questions.create(org, admin, space, null, Type.SINGLE, id());
    QuestionContent content =
        json.readValue(
            "{\"type\":\"SINGLE\",\"title\":\"题目\",\"body\":{\"text\":\"题干\",\"options\":[{\"id\":\"a\",\"text\":\"甲\"},{\"id\":\"b\",\"text\":\"乙\"}]},\"solution\":{\"optionId\":\"a\"},\"analysis\":\"SECRET-ANSWER\"}",
            QuestionContent.class);
    questions.save(org, admin, q.id(), 0, content);
    var completed = questions.complete(org, admin, q.id(), 1);
    var p = papers.create(org, admin, "试卷", id());
    paper = p.id();
    var layout =
        new Structure(
            List.of(),
            List.of(
                new Section(
                    "s",
                    "章节",
                    List.of(
                        new Group(
                            "g",
                            Type.SINGLE,
                            1,
                            new BigDecimal("5.00"),
                            null,
                            null,
                            null,
                            null)))));
    snapshot =
        papers
            .submitSnapshot(
                org,
                admin,
                paper,
                0,
                new Submission(
                    "试卷",
                    layout,
                    List.of(
                        new SubmittedItem(
                            "g:1",
                            completed.questionId(),
                            completed.versionId(),
                            space,
                            completed.refId(),
                            content))))
            .id();
  }

  Config config(List<Coordinate> selectors) {
    return new Config(
        "正式考试",
        snapshot,
        LocalDateTime.now(ZoneOffset.UTC).plusHours(2),
        LocalDateTime.now(ZoneOffset.UTC).plusHours(4),
        60,
        selectors);
  }

  Config config() {
    return config(List.of(new Coordinate(clazz, classStudents)));
  }

  ExamModel.View draft() {
    return exams.create(org, admin, clazz, config(), id());
  }

  ExamModel.View publish(ExamModel.View e) {
    var p = exams.preview(org, admin, e.id(), e.revision());
    return exams.publish(org, admin, e.id(), e.revision(), p.digest());
  }

  long candidates() {
    return sql.queryForObject(
        "SELECT COUNT(*) FROM exam_candidate WHERE org_id=?", Long.class, org);
  }

  void error(int status, org.junit.jupiter.api.function.Executable f) {
    assertEquals(status, assertThrows(DomainException.class, f).status());
  }

  @Test
  void readsDoNotWaitForOrganizationWritesAndPublishStillRevalidates() {
    var e = draft();
    try (var pool = Executors.newSingleThreadExecutor()) {
      var preview = transaction.execute(status -> {
        var locked = db.lock(org);
        db.bump(org);
        var read = pool.submit(() -> {
          assertEquals(locked.policyRevision(), orgs.view(org, admin).get("policyRevision"));
          assertFalse(orgs.audits(org, admin, manager).isEmpty());
          return exams.preview(org, admin, e.id(), e.revision());
        });
        return assertDoesNotThrow(() -> read.get(5, TimeUnit.SECONDS));
      });
      assertEquals(1, preview.count());
      sql.update("UPDATE account SET active=FALSE WHERE id=?", studentAccount);
      error(409, () -> exams.publish(org, admin, e.id(), e.revision(), preview.digest()));
      assertEquals(0, candidates());
    }
  }

  @Test
  void coordinatesResolveInheritedMembersAndUnionDeduplicatesWithTrace() {
    var c =
        config(
            List.of(
                new Coordinate(grade, students),
                new Coordinate(clazz, classStudents),
                new Coordinate(clazz, classStudents)));
    var e = exams.create(org, admin, grade, c, id());
    var p = exams.preview(org, admin, e.id(), 0);
    assertEquals(1, p.count());
    assertEquals(2, p.candidates().getFirst().sources().size());
    assertEquals(0, candidates());
    assertEquals(2, e.selectors().size());
  }

  @Test
  void siblingAndAncestorCoordinatesCannotEnterClassExam() {
    error(
        404,
        () ->
            exams.create(
                org, admin, clazz, config(List.of(new Coordinate(grade, students))), id()));
    var r = orgs.addRole(org, admin, manager, sibling, null, "学生");
    error(
        404,
        () ->
            exams.create(
                org, admin, clazz, config(List.of(new Coordinate(sibling, r.id()))), id()));
    error(
        404,
        () ->
            exams.create(
                org, admin, clazz, config(List.of(new Coordinate(clazz, students))), id()));
  }

  @Test
  void missingLocalIdentityDoesNotInheritWholeAncestorPopulation() {
    var e = draft();
    orgs.nodeMembership(org, admin, manager, clazz, student, false);
    assertEquals(0, exams.preview(org, admin, e.id(), 0).count());
  }

  @Test
  void publishFreezesRosterAndSnapshotDespiteMembershipAndPaperChanges() {
    var e = publish(draft());
    assertEquals("PUBLISHED", e.state());
    assertEquals(1, e.candidateCount());
    orgs.nodeMembership(org, admin, manager, clazz, student, false);
    orgs.appointment(org, admin, manager, students, student, false);
    var roster = exams.candidates(org, admin, e.id(), "", 20).items();
    assertEquals(student, roster.getFirst().memberId());
    assertEquals(1, exams.mine(org, studentAccount, "", 20).items().size());
    papers.reopen(org, admin, paper, 1);
    var newer = papers.complete(org, admin, paper, 2);
    assertNotEquals(snapshot, newer.latestSnapshotId());
    assertEquals(snapshot, exams.paper(org, admin, e.id()).id());
  }

  @Test
  void savedSnapshotCanPublishAfterOriginalReadIsRevokedAndWithoutAssemblyPermission() {
    var e = draft();
    orgs.configureSpace(org, admin, manager, manager, space, 0);
    orgs.configure(org, admin, manager, manager, Capability.PAPER_ASSEMBLE, false);
    var result = publish(e);
    assertEquals(snapshot, exams.paper(org, admin, result.id()).id());
    assertEquals("a", exams.answer(org, admin, result.id(), "g:1").solution().optionId());
  }

  @Test
  void rosterChangedAfterPreviewRequiresNewPreviewAndLeavesNoPartialWrites() {
    var e = draft();
    var p = exams.preview(org, admin, e.id(), 0);
    orgs.nodeMembership(org, admin, manager, clazz, student, false);
    error(409, () -> exams.publish(org, admin, e.id(), 0, p.digest()));
    assertEquals(0, candidates());
    assertEquals(
        0,
        sql.queryForObject(
            "SELECT COUNT(*) FROM exam_snapshot_binding WHERE org_id=?", Integer.class, org));
    assertEquals("DRAFT", exams.read(org, admin, e.id()).state());
  }

  @Test
  void emptyRosterCannotPublish() {
    orgs.nodeMembership(org, admin, manager, clazz, student, false);
    var e = draft();
    var p = exams.preview(org, admin, e.id(), 0);
    error(422, () -> exams.publish(org, admin, e.id(), 0, p.digest()));
    assertEquals(0, candidates());
  }

  @Test
  void disabledMemberAndAccountExcludedBeforePublicationButRecordsRetainedAfterward() {
    var e = publish(draft());
    sql.update("UPDATE org_member SET active=FALSE WHERE org_id=? AND id=?", org, student);
    assertEquals(1, exams.candidates(org, admin, e.id(), "", 20).items().size());
    error(403, () -> exams.myEntry(org, studentAccount, e.id()));
    var second = draft();
    assertEquals(0, exams.preview(org, admin, second.id(), 0).count());
    sql.update("UPDATE org_member SET active=TRUE WHERE org_id=? AND id=?", org, student);
    sql.update("UPDATE account SET active=FALSE WHERE id=?", studentAccount);
    assertEquals(0, exams.preview(org, admin, second.id(), 0).count());
  }

  @Test
  void rootManagerCannotOrganizeAtClassWithoutExplicitContextPermission() {
    var local =
        db.roles(org).stream()
            .filter(r -> r.nodeId().equals(clazz) && r.name().equals("教务"))
            .findFirst()
            .orElseThrow();
    orgs.configure(org, admin, manager, local.id(), Capability.EXAM_ORGANIZE, false);
    error(403, () -> draft());
  }

  @Test
  void unauthorizedStudentCannotSeeRosterPaperOrAnswerAndOwnEntryHasNoSecrets() throws Exception {
    var e = publish(draft());
    String base = "/api/organizations/" + org + "/exams/" + e.id();
    var auth = httpBasic(db.account(studentAccount).loginKey(), "test-password-123");
    String text =
        mvc.perform(get(base + "/my-entry").with(auth))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.candidateId").exists())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertFalse(text.contains("SECRET-ANSWER"));
    assertFalse(text.contains("snapshotId"));
    mvc.perform(get(base + "/candidates").with(auth)).andExpect(status().isForbidden());
    mvc.perform(get(base + "/paper").with(auth)).andExpect(status().isForbidden());
    mvc.perform(get(base + "/paper/items/g:1/reference-answer").with(auth))
        .andExpect(status().isForbidden());
    mvc.perform(get(base)).andExpect(status().isUnauthorized());
  }

  @Test
  void publishedExamCannotBeEditedDeletedOrRepreviewed() {
    var e = publish(draft());
    error(409, () -> exams.configure(org, admin, e.id(), 1, config()));
    error(409, () -> exams.discard(org, admin, e.id(), 1));
    error(409, () -> exams.preview(org, admin, e.id(), 1));
  }

  @Test
  void publicationRetryDoesNotRecomputeRosterOrDuplicateBindings() {
    var e = draft();
    var p = exams.preview(org, admin, e.id(), 0);
    var first = exams.publish(org, admin, e.id(), 0, p.digest());
    orgs.nodeMembership(org, admin, manager, clazz, student, false);
    assertEquals(first, exams.publish(org, admin, e.id(), 0, p.digest()));
    assertEquals(1, candidates());
    error(409, () -> exams.publish(org, admin, e.id(), 0, "0".repeat(64)));
  }

  @Test
  void concurrentIdenticalPublicationCreatesExactlyOneRoster() throws Exception {
    var e = draft();
    var p = exams.preview(org, admin, e.id(), 0);
    var pool = Executors.newFixedThreadPool(2);
    try {
      var futures =
          pool.invokeAll(
              List.of(
                  () -> exams.publish(org, admin, e.id(), 0, p.digest()),
                  () -> exams.publish(org, admin, e.id(), 0, p.digest())));
      assertEquals(futures.get(0).get(), futures.get(1).get());
      assertEquals(1, candidates());
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void unavailableSnapshotRollsBackWholePublication() {
    var e = draft();
    var p = exams.preview(org, admin, e.id(), 0);
    sql.update("UPDATE resource SET available=FALSE WHERE org_id=? AND id=?", org, snapshot);
    error(404, () -> exams.publish(org, admin, e.id(), 0, p.digest()));
    assertEquals(0, candidates());
    assertEquals("DRAFT", exams.read(org, admin, e.id()).state());
  }

  @Test
  void boundSnapshotsPreventPaperDeletionIncludingCancelledExams() {
    var e = publish(draft());
    error(409, () -> papers.discard(org, admin, paper, 1));
    exams.cancel(org, admin, e.id(), 1, "取消");
    error(409, () -> papers.discard(org, admin, paper, 1));
    assertEquals(snapshot, exams.paper(org, admin, e.id()).id());
  }

  @Test
  void takeoverChangesBusinessOwnerWithoutRequiringOriginalPaperOwnership() {
    var e = publish(draft());
    String other = orgs.createAccount(platform, id(), "test-password-123");
    var m = orgs.addMember(org, admin, manager, other, "新教务");
    var role =
        db.roles(org).stream()
            .filter(r -> r.nodeId().equals(clazz) && r.name().equals("教务"))
            .findFirst()
            .orElseThrow();
    orgs.appointment(org, admin, manager, role.id(), m.id(), true);
    error(404, () -> exams.read(org, other, e.id()));
    assertTrue(
        exams.takeoverChoices(org, other, clazz, "", 20).items().stream()
            .anyMatch(x -> x.id().equals(e.id())));
    var taken = exams.takeover(org, other, e.id(), 1, "接手考试");
    assertEquals(m.id(), taken.ownerMemberId());
    error(404, () -> exams.read(org, admin, e.id()));
    assertEquals(snapshot, exams.paper(org, other, e.id()).id());
    assertEquals("a", exams.answer(org, other, e.id(), "g:1").solution().optionId());
  }

  @Test
  void draftSnapshotOwnershipMustStillBeValidAtPublication() {
    var e = draft();
    var p = exams.preview(org, admin, e.id(), 0);
    String receiver = orgs.createAccount(platform, id(), "test-password-123");
    var m = orgs.addMember(org, admin, manager, receiver, "组卷教师");
    var r = orgs.addRole(org, admin, manager, root, null, "组卷人");
    orgs.configure(org, admin, manager, r.id(), Capability.PAPER_ASSEMBLE, true);
    orgs.appointment(org, admin, manager, r.id(), m.id(), true);
    papers.transfer(org, admin, paper, 1, m.id());
    error(404, () -> exams.publish(org, admin, e.id(), 0, p.digest()));
    assertEquals(0, candidates());
  }

  @Test
  void foreignOrganizationCannotSupplyCoordinatesSnapshotOrReadExam() {
    var e = draft();
    var other = orgs.create(platform, "其他机构", admin);
    var r = db.roles(other.id()).getFirst();
    error(
        404,
        () ->
            exams.create(
                org,
                admin,
                clazz,
                config(List.of(new Coordinate(other.rootNodeId(), r.id()))),
                id()));
    error(
        404,
        () ->
            exams.create(
                other.id(),
                admin,
                other.rootNodeId(),
                config(List.of(new Coordinate(other.rootNodeId(), r.id()))),
                id()));
    error(404, () -> exams.read(other.id(), admin, e.id()));
  }

  @Test
  void createIsIdempotentAndDifferentPayloadConflicts() {
    Config c = config();
    String key = id();
    var first = exams.create(org, admin, clazz, c, key);
    assertEquals(first, exams.create(org, admin, clazz, c, key));
    var different =
        new Config(
            "改名", c.snapshotId(), c.startAt(), c.endAt(), c.durationMinutes(), c.selectors());
    error(409, () -> exams.create(org, admin, clazz, different, key));
  }

  @Test
  void pastStartAndMalformedTimesCannotPublish() {
    var c = config();
    var old =
        new Config(
            c.title(),
            snapshot,
            LocalDateTime.now(ZoneOffset.UTC).minusHours(1),
            c.endAt(),
            60,
            c.selectors());
    var e = exams.create(org, admin, clazz, old, id());
    var p = exams.preview(org, admin, e.id(), 0);
    error(409, () -> exams.publish(org, admin, e.id(), 0, p.digest()));
    error(
        400,
        () ->
            exams.create(
                org,
                admin,
                clazz,
                new Config("坏时间", snapshot, c.endAt(), c.startAt(), 60, c.selectors()),
                id()));
  }

  @Test
  void cancellationRetainsRosterAndEntryAndIsIdempotent() {
    var e = publish(draft());
    var cancelled = exams.cancel(org, admin, e.id(), 1, "停考");
    assertEquals(cancelled, exams.cancel(org, admin, e.id(), 1, "停考"));
    assertEquals(1, candidates());
    assertEquals("CANCELLED", exams.myEntry(org, studentAccount, e.id()).state());
  }

  @Test
  void staleDraftEditsAndPreviewRevisionsAreRejected() {
    var e = draft();
    exams.configure(org, admin, e.id(), 0, config());
    error(409, () -> exams.configure(org, admin, e.id(), 0, config()));
    error(409, () -> exams.preview(org, admin, e.id(), 0));
  }

  @Test
  void draftDeletionHidesExamAndDoesNotCreateRoster() {
    var e = draft();
    exams.discard(org, admin, e.id(), 0);
    error(404, () -> exams.read(org, admin, e.id()));
    assertEquals(0, candidates());
  }

  @Test
  void httpCreatePreviewPublishAndRosterRoundTrip() throws Exception {
    String base = "/api/organizations/" + org + "/exams";
    var auth = httpBasic(db.account(admin).loginKey(), "test-password-123");
    String text =
        mvc.perform(
                post(base)
                    .with(auth)
                    .header("Idempotency-Key", id())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsString(Map.of("contextId", clazz, "config", config()))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String exam = json.readTree(text).get("id").asText();
    text =
        mvc.perform(
                post(base + "/" + exam + "/candidate-preview")
                    .with(auth)
                    .contentType("application/json")
                    .content("{\"revision\":0}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.count").value(1))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String digest = json.readTree(text).get("digest").asText();
    mvc.perform(
            post(base + "/" + exam + "/publish")
                .with(auth)
                .contentType("application/json")
                .content(
                    json.writeValueAsString(Map.of("revision", 0, "expectedRosterDigest", digest))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.candidateCount").value(1));
    mvc.perform(get(base + "/" + exam + "/candidates").with(auth))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].memberId").value(student));
  }

  @Test
  void organizerWorkspaceListsOnlyAuthorizedContextsAndOwnedDraftSnapshots() throws Exception {
    var role =
        db.roles(org).stream()
            .filter(r -> r.nodeId().equals(clazz) && r.name().equals("教务"))
            .findFirst()
            .orElseThrow();
    String other = orgs.createAccount(platform, id(), "test-password-123");
    var m = orgs.addMember(org, admin, manager, other, "下级教务");
    orgs.appointment(org, admin, manager, role.id(), m.id(), true);
    var draft = draft();
    String path = "/api/organizations/" + org + "/exams";
    var owner = httpBasic(db.account(admin).loginKey(), "test-password-123");
    var organizer = httpBasic(db.account(other).loginKey(), "test-password-123");
    var learner = httpBasic(db.account(studentAccount).loginKey(), "test-password-123");

    mvc.perform(get(path + "/contexts")).andExpect(status().isUnauthorized());
    mvc.perform(get(path + "/contexts").with(learner))
        .andExpect(status().isOk())
        .andExpect(content().json("[]"));
    mvc.perform(get(path + "/contexts").with(organizer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].id").value(clazz))
        .andExpect(jsonPath("$[0].path[2]").value("一班"));
    mvc.perform(get(path).param("contextId", sibling).with(organizer))
        .andExpect(status().isForbidden());
    mvc.perform(get(path).param("contextId", clazz).with(owner))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].id").value(draft.id()));
    mvc.perform(get(path).param("contextId", clazz).with(organizer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isEmpty());
    var takeovers = path + "/contexts/" + clazz + "/takeovers";
    mvc.perform(get(takeovers).with(owner))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isEmpty());
    mvc.perform(get(takeovers).with(organizer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].id").value(draft.id()));

    String preview = path + "/contexts/" + clazz + "/snapshots/" + snapshot;
    String body =
        mvc.perform(get(preview).with(owner))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.body.items[0].content.title").value("题目"))
            .andExpect(jsonPath("$.body.items[0].content.solution").doesNotExist())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertFalse(body.contains("SECRET-ANSWER"));
    mvc.perform(get(preview).with(organizer)).andExpect(status().isNotFound());
    mvc.perform(get(preview).with(learner)).andExpect(status().isForbidden());
  }

  @Test
  void coordinateViewIsBoundedByExamContext() {
    var options = exams.coordinateChoices(org, admin, clazz, "", 100).items();
    assertTrue(options.stream().anyMatch(c -> c.roleId().equals(classStudents)));
    assertTrue(options.stream().allMatch(c -> c.nodeId().equals(clazz)));
    assertFalse(options.stream().anyMatch(c -> c.roleId().equals(students)));
  }

  @Test
  void candidateLimitRejectsRatherThanSilentlyTruncating() {
    String account = orgs.createAccount(platform, id(), "test-password-123");
    var m = orgs.addMember(org, admin, manager, account, "乙同学");
    orgs.appointment(org, admin, manager, classStudents, m.id(), true);
    var e = draft();
    ReflectionTestUtils.setField(exams, "maxCandidates", 1);
    try {
      error(422, () -> exams.preview(org, admin, e.id(), 0));
      assertEquals(0, candidates());
    } finally {
      ReflectionTestUtils.setField(exams, "maxCandidates", 1000);
    }
  }

  @Test
  void newMembersDoNotJoinPublishedRosterAndStoredNameIsHistorical() {
    var e = publish(draft());
    String account = orgs.createAccount(platform, id(), "test-password-123");
    var m = orgs.addMember(org, admin, manager, account, "新同学");
    orgs.appointment(org, admin, manager, classStudents, m.id(), true);
    sql.update("UPDATE org_member SET name='改名' WHERE org_id=? AND id=?", org, student);
    var frozen = exams.candidates(org, admin, e.id(), "", 20).items();
    assertEquals(1, frozen.size());
    assertEquals("甲同学", frozen.getFirst().memberName());
    error(404, () -> exams.myEntry(org, account, e.id()));
    assertTrue(exams.mine(org, account, "", 20).items().isEmpty());
  }

  @Test
  void missingRetainedAttachmentPreventsPublication() throws Exception {
    var q = questions.create(org, admin, space, null, Type.SINGLE, id());
    byte[] png = new byte[] {(byte) 137, 80, 78, 71, 13, 10, 26, 10, 1, 2, 3};
    var attachment =
        questions.upload(
            org, admin, q.id(), 0, QuestionContent.Purpose.BODY, "body.png", "image/png", png);
    var existing = exams.snapshotChoices(org, admin, clazz, "", 100).items().getFirst();
    var original = papers.snapshotAnswer(org, admin, paper, existing.id(), "g:1");
    var tree = (com.fasterxml.jackson.databind.node.ObjectNode) json.valueToTree(original);
    ((com.fasterxml.jackson.databind.node.ObjectNode) tree.get("body"))
        .putArray("attachments")
        .add(attachment.id());
    var content = json.treeToValue(tree, QuestionContent.class);
    questions.save(org, admin, q.id(), 0, content);
    var completed = questions.complete(org, admin, q.id(), 1);
    var p = papers.create(org, admin, "附件卷", id());
    var layout = papers.snapshot(org, admin, paper, snapshot).body().structure();
    var saved =
        papers.submitSnapshot(
            org,
            admin,
            p.id(),
            0,
            new Submission(
                "附件卷",
                layout,
                List.of(
                    new SubmittedItem(
                        "g:1",
                        completed.questionId(),
                        completed.versionId(),
                        space,
                        completed.refId(),
                        content))));
    var c = config();
    var e =
        exams.create(
            org,
            admin,
            clazz,
            new Config(
                c.title(), saved.id(), c.startAt(), c.endAt(), c.durationMinutes(), c.selectors()),
            id());
    var preview = exams.preview(org, admin, e.id(), 0);
    sql.update(
        "UPDATE question_attachment SET file_data=NULL WHERE org_id=? AND id=?",
        org,
        attachment.id());
    error(404, () -> exams.publish(org, admin, e.id(), 0, preview.digest()));
    assertEquals(0, candidates());
    assertEquals("DRAFT", exams.read(org, admin, e.id()).state());
  }

  @Test
  void losingOrganizationPermissionClosesOwnerAndRetryEntrances() {
    var e = draft();
    var preview = exams.preview(org, admin, e.id(), 0);
    exams.publish(org, admin, e.id(), 0, preview.digest());
    var local =
        db.roles(org).stream()
            .filter(r -> r.nodeId().equals(clazz) && r.name().equals("教务"))
            .findFirst()
            .orElseThrow();
    orgs.configure(org, admin, manager, local.id(), Capability.EXAM_ORGANIZE, false);
    error(403, () -> exams.publish(org, admin, e.id(), 0, preview.digest()));
    error(403, () -> exams.candidates(org, admin, e.id(), "", 20));
    error(403, () -> exams.paper(org, admin, e.id()));
  }
}
