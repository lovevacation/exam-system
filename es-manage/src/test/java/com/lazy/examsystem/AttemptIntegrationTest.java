package com.lazy.examsystem;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.*;
import com.lazy.examsystem.common.*;
import com.lazy.examsystem.common.permission.PeopleSelector.Coordinate;
import com.lazy.examsystem.exam.jobs.AttemptSweep;
import com.lazy.examsystem.exam.model.AttemptModel;
import com.lazy.examsystem.exam.model.AttemptModel.Answer;
import com.lazy.examsystem.exam.model.ExamModel;
import com.lazy.examsystem.exam.persistence.AttemptMapper;
import com.lazy.examsystem.exam.service.AttemptService;
import com.lazy.examsystem.exam.service.ExamService;
import com.lazy.examsystem.organization.service.OrganizationService;
import com.lazy.examsystem.paper.model.PaperModel.*;
import com.lazy.examsystem.paper.model.PaperSnapshotModel.*;
import com.lazy.examsystem.paper.service.PaperService;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.Rows.*;
import com.lazy.examsystem.question.model.QuestionContent;
import com.lazy.examsystem.question.model.QuestionContent.*;
import com.lazy.examsystem.question.service.QuestionService;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:attempts;DB_CLOSE_DELAY=-1",
      "exam.bootstrap.login=",
      "exam.bootstrap.password=",
      "exam.attempts.sweep-enabled=false",
      "exam.submission-queue.enabled=false"
    })
@AutoConfigureMockMvc
@Import(AttemptIntegrationTest.TimeConfig.class)
class AttemptIntegrationTest {
  static final Instant BASE = Instant.parse("2040-01-01T00:00:00Z");

  static class MutableClock extends Clock {
    private final AtomicReference<Instant> value = new AtomicReference<>(BASE);
    private final AtomicInteger reads = new AtomicInteger();
    private final ThreadLocal<Runnable> beforeRead = new ThreadLocal<>();
    volatile int jumpAt = -1;
    volatile Instant jumpTo;

    void set(Instant t) {
      value.set(t);
      reads.set(0);
      jumpAt = -1;
    }

    void jumpOnRead(int n, Instant t) {
      reads.set(0);
      jumpTo = t;
      jumpAt = n;
    }

    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    public Clock withZone(ZoneId zone) {
      return Clock.fixed(value.get(), zone);
    }

    public Instant instant() {
      var action = beforeRead.get();
      if (action != null) {
        beforeRead.remove();
        action.run();
      }
      if (jumpAt > 0 && reads.incrementAndGet() >= jumpAt) {
        value.set(jumpTo);
        jumpAt = -1;
      }
      return value.get();
    }
  }

  @TestConfiguration
  static class TimeConfig {
    @Bean
    @Primary
    MutableClock testClock() {
      return new MutableClock();
    }
  }

  @Autowired AttemptService attempts;
  @Autowired ExamService exams;
  @Autowired PaperService papers;
  @Autowired QuestionService questions;
  @Autowired OrganizationService orgs;
  @Autowired OrgMapper db;
  @Autowired AttemptMapper adb;
  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate sql;
  @Autowired PasswordEncoder encoder;
  @Autowired MockMvc mvc;
  @Autowired MutableClock time;
  String platform,
      admin,
      org,
      root,
      manager,
      students,
      student,
      studentAccount,
      other,
      otherAccount,
      space,
      paper,
      snapshot,
      exam,
      bodyFile,
      answerFile;
  Instant start = BASE.plusSeconds(60), end = BASE.plusSeconds(7200);

  String id() {
    return UUID.randomUUID().toString();
  }

  LocalDateTime local(Instant t) {
    return LocalDateTime.ofInstant(t, ZoneOffset.UTC);
  }

  @BeforeEach
  void setup() throws Exception {
    time.set(BASE);
    platform = id();
    db.insertAccount(
        new Account(platform, platform, encoder.encode("test-password-123"), true, true));
    admin = orgs.createAccount(platform, id(), "test-password-123");
    var o = orgs.create(platform, "作答测试", admin);
    org = o.id();
    root = o.rootNodeId();
    manager = db.roles(org).getFirst().id();
    students = orgs.addRole(org, admin, manager, root, null, "学生").id();
    studentAccount = orgs.createAccount(platform, id(), "test-password-123");
    student = orgs.addMember(org, admin, manager, studentAccount, "考生甲").id();
    orgs.appointment(org, admin, manager, students, student, true);
    otherAccount = orgs.createAccount(platform, id(), "test-password-123");
    other = orgs.addMember(org, admin, manager, otherAccount, "考生乙").id();
    space = orgs.createSpace(org, admin, manager, "题源");
    var q = questions.create(org, admin, space, null, Type.SINGLE, id());
    bodyFile =
        questions
            .upload(
                org,
                admin,
                q.id(),
                0,
                Purpose.BODY,
                "body.png",
                "image/png",
                new byte[] {(byte) 137, 80, 78, 71, 13, 10, 26, 10, 1})
            .id();
    answerFile =
        questions
            .upload(
                org,
                admin,
                q.id(),
                0,
                Purpose.ANSWER,
                "answer.pdf",
                "application/pdf",
                "%PDF-1.4\nsecret".getBytes())
            .id();
    var content =
        json.readValue(
            "{\"type\":\"SINGLE\",\"title\":\"单选\",\"body\":{\"text\":\"固定题干\",\"options\":[{\"id\":\"a\",\"text\":\"甲\"},{\"id\":\"b\",\"text\":\"乙\"}],\"attachments\":[\""
                + bodyFile
                + "\"]},\"solution\":{\"optionId\":\"a\",\"attachments\":[\""
                + answerFile
                + "\"]},\"analysis\":\"NEVER-LEAK-REFERENCE\"}",
            QuestionContent.class);
    questions.save(org, admin, q.id(), 0, content);
    var c = questions.complete(org, admin, q.id(), 1);
    paper = papers.create(org, admin, "试卷", id()).id();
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
                            "g:1", c.questionId(), c.versionId(), space, c.refId(), content))))
            .id();
    var e = exams.create(org, admin, root, config(), id());
    var preview = exams.preview(org, admin, e.id(), 0);
    exam = exams.publish(org, admin, e.id(), 0, preview.digest()).id();
  }

  ExamModel.Config config() {
    return new ExamModel.Config(
        "考试", snapshot, local(start), local(end), 30, List.of(new Coordinate(root, students)));
  }

  AttemptModel.View open() {
    time.set(start);
    return attempts.start(org, studentAccount, exam).attempt();
  }

  Answer choice(String id) {
    return new Answer(id, null, null, null, null, null, null, null);
  }

  Map<String, Answer> patch(String id) {
    return Map.of("g:1", choice(id));
  }

  void error(int code, org.junit.jupiter.api.function.Executable f) {
    assertEquals(code, assertThrows(DomainException.class, f).status());
  }

  long count() {
    return sql.queryForObject("SELECT COUNT(*) FROM exam_attempt WHERE org_id=?", Long.class, org);
  }

  @Test
  @org.junit.jupiter.api.condition.EnabledIfSystemProperty(
      named = "exam.test.redis",
      matches = "true")
  void redisExamCacheKeepsOnlyQuestionProjectionAndRespectsClose() {
    String key = "exam:read:v1:exam:" + org + ":" + exam + ":" + snapshot;
    var redis = redisTemplate.opsForValue();
    assertNull(redis.get(key));
    open();
    var cached = redis.get(key);
    assertNotNull(cached);
    assertTrue(cached.contains("固定题干"));
    assertFalse(cached.contains("NEVER-LEAK-REFERENCE"));
    assertFalse(cached.contains(answerFile));
    assertEquals(snapshot, attempts.paper(org, studentAccount, exam).snapshotId());
    redisTemplate.delete(key);
    time.set(end.plusSeconds(60));
    attempts.reconcileMember(org, exam, student);
    assertNotNull(redis.get(key));
    error(409, () -> attempts.paper(org, studentAccount, exam));
    redisTemplate.delete(key);
    time.set(end.plusSeconds(301));
    attempts.reconcileMember(org, exam, student);
    assertNull(redis.get(key));
  }

  @Autowired org.springframework.data.redis.core.StringRedisTemplate redisTemplate;

  @Test
  void beforeStartCannotReadPaperOrStartAndDoesNotAllocateAttempt() {
    error(409, () -> attempts.start(org, studentAccount, exam));
    error(409, () -> attempts.paper(org, studentAccount, exam));
    assertEquals(0, count());
    assertNull(attempts.current(org, studentAccount, exam).attempt());
  }

  @Test
  void startIsIdempotentAndDeadlineNeverResets() {
    var a = open();
    time.set(start.plusSeconds(500));
    var b = attempts.start(org, studentAccount, exam).attempt();
    assertEquals(a, b);
    assertEquals(local(start.plusSeconds(1800)), a.deadlineAt());
    assertEquals(1, count());
  }

  @Test
  void deadlineIsCappedByExamEnd() {
    time.set(end.minusSeconds(30));
    var a = attempts.start(org, studentAccount, exam).attempt();
    assertEquals(local(end), a.deadlineAt());
  }

  @Test
  void finalSaveTimeStaysStableAcrossResumeAndIsInsideTheDefaultWindow() {
    time.set(start);
    var started = attempts.start(org, studentAccount, exam);
    var deadline = started.attempt().deadlineAt();
    assertFalse(started.finalSaveAt().isBefore(deadline.minusSeconds(60)));
    assertFalse(started.finalSaveAt().isAfter(deadline.minusSeconds(20)));

    time.set(start.plusSeconds(30));
    assertEquals(started.finalSaveAt(), attempts.current(org, studentAccount, exam).finalSaveAt());
    assertTrue(attempts.save(org, studentAccount, exam, 0, Map.of()).accepted());
    assertEquals(started.finalSaveAt(), attempts.start(org, studentAccount, exam).finalSaveAt());
    assertTrue(attempts.submit(org, studentAccount, exam, 1, Map.of()).accepted());
    assertNull(attempts.current(org, studentAccount, exam).finalSaveAt());
  }

  @Test
  void finalSaveTimeFitsAnAttemptStartedNearTheExamEnd() {
    time.set(end.minusSeconds(7));
    var session = attempts.start(org, studentAccount, exam);
    assertFalse(session.finalSaveAt().isBefore(session.attempt().startedAt()));
    assertTrue(session.finalSaveAt().isBefore(session.attempt().deadlineAt()));
  }

  @Test
  void concurrentStartsAllocateOneAttempt() throws Exception {
    time.set(start);
    var pool = Executors.newFixedThreadPool(2);
    try {
      var fs =
          pool.invokeAll(
              List.of(
                  () -> attempts.start(org, studentAccount, exam),
                  () -> attempts.start(org, studentAccount, exam)));
      assertEquals(fs.get(0).get(), fs.get(1).get());
      assertEquals(1, count());
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void studentPaperAndAttachmentsExposeNoReferenceAnswerOrSourceIds() throws Exception {
    open();
    String url = "/api/organizations/" + org + "/exams/" + exam + "/attempt";
    var auth = httpBasic(db.account(studentAccount).loginKey(), "test-password-123");
    String raw =
        mvc.perform(get(url + "/paper").with(auth))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    for (String hidden :
        List.of(
            "NEVER-LEAK-REFERENCE",
            "solution",
            "analysis",
            "questionId",
            "versionId",
            "sourceWeight",
            "contentHash",
            answerFile)) assertFalse(raw.contains(hidden), hidden);
    assertEquals(
        "固定题干",
        json.readTree(raw).get("items").get(0).get("content").get("body").get("text").asText());
    mvc.perform(get(url + "/paper/items/g:1/attachments/" + bodyFile + "?answer=true").with(auth))
        .andExpect(status().isOk());
    mvc.perform(get(url + "/paper/items/g:1/attachments/" + answerFile).with(auth))
        .andExpect(status().isNotFound());
  }

  @Test
  void onlyFrozenCandidateCanStartEvenOrganizerCannotImpersonate() {
    time.set(start);
    error(404, () -> attempts.start(org, otherAccount, exam));
    error(404, () -> attempts.start(org, admin, exam));
    assertEquals(0, count());
  }

  @Test
  void removingLiveIdentityDoesNotRemoveFrozenCandidateAccess() {
    orgs.appointment(org, admin, manager, students, student, false);
    assertNotNull(open());
    assertEquals(snapshot, attempts.paper(org, studentAccount, exam).snapshotId());
  }

  @Test
  void disabledMemberOrAccountCannotResumeAttempt() {
    open();
    sql.update("UPDATE org_member SET active=FALSE WHERE org_id=? AND id=?", org, student);
    error(403, () -> attempts.current(org, studentAccount, exam));
    sql.update("UPDATE org_member SET active=TRUE WHERE org_id=? AND id=?", org, student);
    sql.update("UPDATE account SET active=FALSE WHERE id=?", studentAccount);
    error(403, () -> attempts.current(org, studentAccount, exam));
  }

  @Test
  void sourceLossDoesNotAffectStartedPaper() {
    open();
    orgs.configureSpace(org, admin, manager, manager, space, 0);
    sql.update("UPDATE resource SET available=FALSE WHERE org_id=? AND type='QUESTION'", org);
    assertEquals(
        "固定题干",
        attempts.paper(org, studentAccount, exam).items().getFirst().content().body().text());
    assertTrue(attempts.save(org, studentAccount, exam, 0, patch("b")).accepted());
  }

  @Test
  void savedAnswersUseRevisionAndNullClearsAQuestion() {
    open();
    var saved = attempts.save(org, studentAccount, exam, 0, patch("b"));
    assertEquals(1, saved.attempt().revision());
    assertEquals("b", saved.attempt().answers().get("g:1").optionId());
    error(409, () -> attempts.save(org, studentAccount, exam, 0, patch("a")));
    Map<String, Answer> clear = new HashMap<>();
    clear.put("g:1", null);
    assertTrue(attempts.save(org, studentAccount, exam, 1, clear).attempt().answers().isEmpty());
  }

  @Test
  void forgedPositionUnknownOptionAndWrongShapeRollBackWholeBatch() {
    open();
    error(
        400,
        () ->
            attempts.save(
                org,
                studentAccount,
                exam,
                0,
                Map.of("g:1", choice("b"), "foreign:1", choice("a"))));
    error(400, () -> attempts.save(org, studentAccount, exam, 0, patch("unknown")));
    error(
        400,
        () ->
            attempts.save(
                org,
                studentAccount,
                exam,
                0,
                Map.of("g:1", new Answer(null, null, null, null, "text", null, null, null))));
    assertEquals(0, attempts.current(org, studentAccount, exam).attempt().revision());
    assertTrue(attempts.current(org, studentAccount, exam).attempt().answers().isEmpty());
  }

  @Test
  void finalAnswerBatchAndSubmissionAreAtomic() {
    open();
    var out = attempts.submit(org, studentAccount, exam, 0, patch("b"));
    assertTrue(out.accepted());
    assertEquals("SUBMITTED", out.attempt().state());
    assertEquals("b", out.attempt().answers().get("g:1").optionId());
    assertEquals("SUBMITTED", exams.myEntry(org, studentAccount, exam).participation());
    error(409, () -> attempts.save(org, studentAccount, exam, 1, patch("a")));
    error(409, () -> attempts.paper(org, studentAccount, exam));
  }

  @Test
  void submitPreparationDoesNotBlockSaveAndStalePreparationCannotOverwriteIt() throws Exception {
    open();
    var preparing = new CountDownLatch(1);
    var resume = new CountDownLatch(1);
    var pool = Executors.newFixedThreadPool(2);
    try {
      var submit =
          pool.submit(
              () -> {
                time.beforeRead.set(
                    () -> {
                      preparing.countDown();
                      try {
                        assertTrue(resume.await(10, TimeUnit.SECONDS));
                      } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(e);
                      }
                    });
                error(409, () -> attempts.submit(org, studentAccount, exam, 0, patch("a")));
              });
      assertTrue(preparing.await(5, TimeUnit.SECONDS));
      var save = pool.submit(() -> attempts.save(org, studentAccount, exam, 0, patch("b")));
      assertTrue(save.get(5, TimeUnit.SECONDS).accepted());
      resume.countDown();
      submit.get(5, TimeUnit.SECONDS);
      var attempt = attempts.current(org, studentAccount, exam).attempt();
      assertEquals("IN_PROGRESS", attempt.state());
      assertEquals(1, attempt.revision());
      assertEquals("b", attempt.answers().get("g:1").optionId());
    } finally {
      resume.countDown();
      pool.shutdownNow();
    }
  }

  @Test
  void invalidFinalBatchDoesNotSealAttempt() {
    open();
    error(400, () -> attempts.submit(org, studentAccount, exam, 0, patch("unknown")));
    assertEquals("IN_PROGRESS", attempts.current(org, studentAccount, exam).attempt().state());
  }

  @Test
  void exactSubmissionRetryIsIdempotentButChangedRequestConflicts() {
    open();
    var first = attempts.submit(org, studentAccount, exam, 0, patch("b"));
    time.set(end.plusSeconds(1));
    var retry = attempts.submit(org, studentAccount, exam, 0, patch("b")).attempt();
    assertEquals(first.attempt().id(), retry.id());
    assertEquals(first.attempt().revision(), retry.revision());
    assertFalse(retry.answersVisible());
    assertTrue(retry.answers().isEmpty());
    error(409, () -> attempts.submit(org, studentAccount, exam, 0, patch("a")));
  }

  @Test
  void concurrentIdenticalSubmissionSealsOnce() throws Exception {
    open();
    var pool = Executors.newFixedThreadPool(2);
    try {
      var fs =
          pool.invokeAll(
              List.of(
                  () -> attempts.submit(org, studentAccount, exam, 0, patch("b")),
                  () -> attempts.submit(org, studentAccount, exam, 0, patch("b"))));
      assertEquals(
          ((AttemptModel.Outcome) fs.get(0).get()).attempt(),
          ((AttemptModel.Outcome) fs.get(1).get()).attempt());
      assertEquals(1, attempts.current(org, studentAccount, exam).attempt().revision());
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void atDeadlineLateSaveSealsOnlyPreviouslySavedAnswers() {
    var a = open();
    attempts.save(org, studentAccount, exam, 0, patch("b"));
    time.set(a.deadlineAt().toInstant(ZoneOffset.UTC));
    var out = attempts.save(org, studentAccount, exam, 1, patch("a"));
    assertFalse(out.accepted());
    assertEquals("DEADLINE_PASSED", out.code());
    assertEquals("AUTO_SUBMITTED", out.attempt().state());
    assertEquals("b", out.attempt().answers().get("g:1").optionId());
    assertEquals(a.deadlineAt(), out.attempt().submittedAt());
  }

  @Test
  void lateSubmitCannotAddItsFinalAnswerPayload() {
    var a = open();
    time.set(a.deadlineAt().toInstant(ZoneOffset.UTC).plusSeconds(1));
    var out = attempts.submit(org, studentAccount, exam, 0, patch("a"));
    assertFalse(out.accepted());
    assertTrue(out.attempt().answers().isEmpty());
    assertEquals("AUTO_SUBMITTED", out.attempt().state());
  }

  @Test
  void crossingDeadlineDuringValidationDoesNotSaveNewAnswers() {
    var a = open();
    time.jumpOnRead(2, a.deadlineAt().toInstant(ZoneOffset.UTC));
    var out = attempts.save(org, studentAccount, exam, 0, patch("a"));
    assertFalse(out.accepted());
    assertTrue(out.attempt().answers().isEmpty());
    assertEquals("AUTO_SUBMITTED", out.attempt().state());
  }

  @Test
  void closedPaperReadStillCommitsAutomaticSubmission() {
    var a = open();
    time.set(a.deadlineAt().toInstant(ZoneOffset.UTC));
    error(409, () -> attempts.paper(org, studentAccount, exam));
    assertEquals("AUTO_SUBMITTED", adb.attempt(org, aCandidate()).state());
  }

  @Test
  void missedExamIsAbsentWithoutAllocatingAttemptOrZeroResult() {
    time.set(end);
    var s = attempts.start(org, studentAccount, exam);
    assertEquals("ABSENT", s.participation());
    assertNull(s.attempt());
    assertEquals(0, count());
    assertEquals("ABSENT", exams.myEntry(org, studentAccount, exam).participation());
  }

  @Test
  void failedLateSaveWithoutStartedAttemptStillPersistsAbsence() {
    time.set(end);
    error(409, () -> attempts.save(org, studentAccount, exam, 0, patch("a")));
    assertEquals(
        "ABSENT",
        sql.queryForObject(
            "SELECT participation FROM exam_candidate WHERE org_id=? AND id=?",
            String.class,
            org,
            aCandidate()));
    assertEquals("ABSENT", exams.myEntry(org, studentAccount, exam).participation());
    assertEquals(0, count());
  }

  @Test
  void sweeperSealsInactiveAccountAndMarksUnstartedAbsent() {
    var a = open();
    sql.update("UPDATE account SET active=FALSE WHERE id=?", studentAccount);
    time.set(end);
    new AttemptSweep(adb, attempts, time).run();
    assertEquals("AUTO_SUBMITTED", adb.attempt(org, aCandidate()).state());
    orgs.appointment(org, admin, manager, students, other, true);
    time.set(BASE);
    var d = exams.create(org, admin, root, config(), id());
    var p = exams.preview(org, admin, d.id(), 0);
    exams.publish(org, admin, d.id(), 0, p.digest());
    time.set(end);
    new AttemptSweep(adb, attempts, time).run();
    assertEquals("ABSENT", exams.myEntry(org, otherAccount, d.id()).participation());
  }

  String aCandidate() {
    return sql.queryForObject(
        "SELECT id FROM exam_candidate WHERE org_id=? AND exam_id=? AND member_id=?",
        String.class,
        org,
        exam,
        student);
  }

  @Test
  void cancellationAndInvalidationAreRejectedAfterStartAndBeforeEnd() {
    open();
    error(409, () -> exams.cancel(org, admin, exam, 1, "停考"));
    error(409, () -> exams.invalidate(org, admin, exam, 1, "试卷问题"));
    var out = attempts.save(org, studentAccount, exam, 0, patch("b"));
    assertTrue(out.accepted());
    assertEquals("IN_PROGRESS", out.attempt().state());
    assertEquals("b", out.attempt().answers().get("g:1").optionId());
    assertNull(out.attempt().submittedAt());
  }

  @Test
  void cancellationBeforeStartDoesNotCreateAttemptOrAbsence() {
    exams.cancel(org, admin, exam, 1, "停考");
    time.set(end);
    var s = attempts.start(org, studentAccount, exam);
    assertEquals("CANCELLED", s.examState());
    assertNull(s.attempt());
    assertEquals("NOT_STARTED", s.participation());
  }

  @Test
  void invalidationAtEndLeavesAutomaticSettlementToTheExistingPath() {
    open();
    attempts.save(org, studentAccount, exam, 0, patch("b"));
    String saved = adb.attempt(org, aCandidate()).answersJson();
    time.set(end);
    error(409, () -> exams.cancel(org, admin, exam, 1, "停考"));
    var invalidated = exams.invalidate(org, admin, exam, 1, "试卷问题");
    assertEquals("INVALIDATED", invalidated.state());
    assertEquals(invalidated, exams.invalidate(org, admin, exam, 1, "试卷问题"));
    assertEquals("IN_PROGRESS", adb.attempt(org, aCandidate()).state());
    new AttemptSweep(adb, attempts, time).run();
    var s = attempts.current(org, studentAccount, exam);
    assertEquals("INVALIDATED", s.examState());
    assertEquals("AUTO_SUBMITTED", s.attempt().state());
    assertEquals(saved, adb.attempt(org, aCandidate()).answersJson());
    assertEquals("INVALIDATED", exams.mine(org, studentAccount, "", 20).items().getFirst().state());
    assertEquals(
        "EXAM_INVALIDATED", attempts.save(org, studentAccount, exam, 1, patch("a")).code());
  }

  @Test
  void foreignOrganizationAndOtherCandidateCannotReadOrMutate() {
    open();
    error(404, () -> attempts.current(org, otherAccount, exam));
    error(404, () -> attempts.save(org, otherAccount, exam, 0, patch("a")));
    var otherOrg = orgs.create(platform, "别机构", studentAccount);
    error(404, () -> attempts.current(otherOrg.id(), studentAccount, exam));
  }

  @Test
  void httpRoundTripRejectsReferenceAnswerFieldsAndUsesCurrentIdentity() throws Exception {
    time.set(start);
    String url = "/api/organizations/" + org + "/exams/" + exam + "/attempt";
    var auth = httpBasic(db.account(studentAccount).loginKey(), "test-password-123");
    mvc.perform(
            post(url + "/start")
                .with(auth)
                .contentType("application/json")
                .content("{\"memberId\":\"someone-else\"}"))
        .andExpect(status().isOk());
    mvc.perform(
            put(url + "/answers")
                .with(auth)
                .contentType("application/json")
                .content(
                    "{\"revision\":0,\"answers\":{\"g:1\":{\"solution\":{\"optionId\":\"a\"}}}}"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            post(url + "/submit")
                .with(auth)
                .contentType("application/json")
                .content("{\"revision\":0,\"answers\":{\"g:1\":{\"optionId\":\"b\"}}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accepted").value(true))
        .andExpect(jsonPath("$.attempt.state").value("SUBMITTED"));
    mvc.perform(get(url)).andExpect(status().isUnauthorized());
  }

  @Test
  void concurrentDifferentSavesCannotSilentlyOverwriteEachOther() throws Exception {
    open();
    var pool = Executors.newFixedThreadPool(2);
    try {
      var fs =
          pool.invokeAll(
              List.of(
                  () -> attempts.save(org, studentAccount, exam, 0, patch("a")),
                  () -> attempts.save(org, studentAccount, exam, 0, patch("b"))));
      int won = 0, conflicted = 0;
      for (var f : fs) {
        try {
          assertTrue(((AttemptModel.Outcome) f.get()).accepted());
          won++;
        } catch (ExecutionException e) {
          assertEquals(409, ((DomainException) e.getCause()).status());
          conflicted++;
        }
      }
      assertEquals(1, won);
      assertEquals(1, conflicted);
      assertEquals(1, attempts.current(org, studentAccount, exam).attempt().revision());
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void answerCapacityLimitRejectsWholeWrite() {
    open();
    ReflectionTestUtils.setField(attempts, "maxBytes", 16);
    try {
      error(413, () -> attempts.save(org, studentAccount, exam, 0, patch("a")));
      assertTrue(attempts.current(org, studentAccount, exam).attempt().answers().isEmpty());
    } finally {
      ReflectionTestUtils.setField(attempts, "maxBytes", 1048576);
    }
  }

  @Test
  void samePersonHasSeparateAttemptsInDifferentExams() {
    var e = exams.create(org, admin, root, config(), id());
    var p = exams.preview(org, admin, e.id(), 0);
    exams.publish(org, admin, e.id(), 0, p.digest());
    var first = open();
    var second = attempts.start(org, studentAccount, e.id()).attempt();
    assertNotEquals(first.id(), second.id());
    attempts.save(org, studentAccount, exam, 0, patch("b"));
    assertTrue(attempts.current(org, studentAccount, e.id()).attempt().answers().isEmpty());
    assertEquals(2, count());
  }

  @Test
  void sweepAndLateManualSubmissionConvergeToOneAutomaticSubmission() throws Exception {
    var a = open();
    time.set(a.deadlineAt().toInstant(ZoneOffset.UTC));
    var pool = Executors.newFixedThreadPool(2);
    try {
      var fs =
          pool.invokeAll(
              List.of(
                  () -> attempts.submit(org, studentAccount, exam, 0, patch("a")),
                  () -> {
                    new AttemptSweep(adb, attempts, time).run();
                    return Boolean.TRUE;
                  }));
      for (var f : fs) assertNotNull(f.get());
      var done = attempts.current(org, studentAccount, exam).attempt();
      assertEquals("AUTO_SUBMITTED", done.state());
      assertEquals(1, done.revision());
      assertTrue(done.answers().isEmpty());
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void crossingDeadlineDuringFinalBatchValidationCannotSubmitNewAnswers() {
    var a = open();
    time.jumpOnRead(2, a.deadlineAt().toInstant(ZoneOffset.UTC));
    var out = attempts.submit(org, studentAccount, exam, 0, patch("a"));
    assertFalse(out.accepted());
    assertTrue(out.attempt().answers().isEmpty());
    assertEquals("AUTO_SUBMITTED", out.attempt().state());
  }
}
