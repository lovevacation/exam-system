package com.lazy.examsystem;

import static org.junit.jupiter.api.Assertions.*;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lazy.examsystem.common.*;
import com.lazy.examsystem.common.logging.RequestTrace;
import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.common.permission.PeopleSelector;
import com.lazy.examsystem.common.permission.PeopleSelector.Coordinate;
import com.lazy.examsystem.exam.jobs.AttemptSweep;
import com.lazy.examsystem.exam.jobs.LearningTestSweep;
import com.lazy.examsystem.exam.jobs.SubmissionProcessor;
import com.lazy.examsystem.exam.jobs.SubmissionWorker;
import com.lazy.examsystem.exam.model.AttemptModel;
import com.lazy.examsystem.exam.model.AttemptModel.Answer;
import com.lazy.examsystem.exam.model.ExamModel;
import com.lazy.examsystem.exam.model.GradingModel;
import com.lazy.examsystem.exam.model.GradingModel.*;
import com.lazy.examsystem.exam.model.GradingModel.View;
import com.lazy.examsystem.exam.model.LearningTest;
import com.lazy.examsystem.exam.model.WrongQuestion.Source;
import com.lazy.examsystem.exam.persistence.AttemptMapper;
import com.lazy.examsystem.exam.persistence.ExamMapper;
import com.lazy.examsystem.exam.persistence.GradingMapper;
import com.lazy.examsystem.exam.persistence.SubmissionJobMapper;
import com.lazy.examsystem.exam.service.AttemptService;
import com.lazy.examsystem.exam.service.ExamService;
import com.lazy.examsystem.exam.service.GradingService;
import com.lazy.examsystem.exam.service.WrongQuestionService;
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
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:grading;DB_CLOSE_DELAY=-1",
      "exam.bootstrap.login=",
      "exam.bootstrap.password=",
      "exam.attempts.sweep-enabled=false",
      "exam.submission-queue.enabled=false"
    })
@AutoConfigureMockMvc
@Import({AttemptIntegrationTest.TimeConfig.class, ExtraQuestionStrategies.class})
class GradingIntegrationTest {
  @Autowired com.lazy.examsystem.exam.service.ClassroomQuizService quizzes;
  @Autowired GradingService grades;
  @Autowired LearningTestSweep learningSweep;
  @Autowired WrongQuestionService notebook;
  @Autowired GradingMapper gdb;
  @Autowired AttemptService attempts;
  @Autowired AttemptMapper adb;
  @Autowired SubmissionJobMapper queue;
  @Autowired ExamService exams;
  @Autowired PaperService papers;
  @Autowired QuestionService questions;
  @Autowired OrganizationService orgs;
  @Autowired OrgMapper db;
  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate sql;
  @Autowired PasswordEncoder encoder;
  @Autowired MockMvc mvc;
  @Autowired AttemptIntegrationTest.MutableClock time;
  String platform,
      admin,
      org,
      root,
      manager,
      year,
      clazz,
      teachers,
      parentTeachers,
      studentRole,
      studentAccount,
      student,
      graderAccount,
      grader,
      secondAccount,
      second,
      space,
      paper,
      snapshot,
      exam;
  String bodyFile, answerFile;
  boolean submitted;
  Instant base = AttemptIntegrationTest.BASE,
      start = base.plusSeconds(60),
      end = base.plusSeconds(3600);

  String id() {
    return UUID.randomUUID().toString();
  }

  BigDecimal n(String n) {
    return new BigDecimal(n);
  }

  String account() {
    return orgs.createAccount(platform, id(), "test-password-123");
  }

  Member member(String account, String name) {
    return orgs.addMember(org, admin, manager, account, name);
  }

  @BeforeEach
  void setup() throws Exception {
    time.set(base);
    platform = id();
    db.insertAccount(
        new Account(platform, platform, encoder.encode("test-password-123"), true, true));
    admin = account();
    var o = orgs.create(platform, "阅卷测试", admin);
    org = o.id();
    root = o.rootNodeId();
    manager = db.roles(org).getFirst().id();
    year = orgs.addNode(org, admin, manager, root, "年级").id();
    clazz = orgs.addNode(org, admin, manager, year, "一班").id();
    var organizer = orgs.addRole(org, admin, manager, clazz, null, "教务");
    orgs.configure(org, admin, manager, organizer.id(), Capability.EXAM_ORGANIZE, true);
    orgs.appointment(org, admin, manager, organizer.id(), orgs.member(org, admin).id(), true);
    parentTeachers = orgs.addRole(org, admin, manager, year, null, "教师").id();
    orgs.configure(org, admin, manager, parentTeachers, Capability.GRADE, true);
    teachers = orgs.addRole(org, admin, manager, clazz, parentTeachers, "教师").id();
    graderAccount = account();
    grader = member(graderAccount, "阅卷甲").id();
    orgs.appointment(org, admin, manager, parentTeachers, grader, true);
    orgs.nodeMembership(org, admin, manager, clazz, grader, true);
    secondAccount = account();
    second = member(secondAccount, "阅卷乙").id();
    orgs.appointment(org, admin, manager, teachers, second, true);
    studentRole = orgs.addRole(org, admin, manager, clazz, null, "学生").id();
    studentAccount = account();
    student = member(studentAccount, "学生").id();
    orgs.appointment(org, admin, manager, studentRole, student, true);
    space = orgs.createSpace(org, admin, manager, "题库");
    List<SubmittedItem> items = new ArrayList<>();
    for (int i = 0; i < 3; i++) {
      Type type = i == 0 ? Type.SINGLE : Type.TEXT;
      var q = questions.create(org, admin, space, null, type, id());
      String extra =
          i == 0
              ? ",\"options\":[{\"id\":\"a\",\"text\":\"甲\"},{\"id\":\"b\",\"text\":\"乙\"}]"
              : "";
      String solution = i == 0 ? "{\"optionId\":\"a\"}" : "{\"text\":\"REFERENCE-SECRET\"}";
      var content =
          json.readValue(
              "{\"type\":\""
                  + type
                  + "\",\"title\":\"题"
                  + i
                  + "\",\"body\":{\"text\":\"题干\""
                  + extra
                  + "},\"solution\":"
                  + solution
                  + ",\"analysis\":\"REFERENCE-SECRET\"}",
              QuestionContent.class);
      if (i == 0) {
        bodyFile =
            questions
                .upload(
                    org,
                    admin,
                    q.id(),
                    0,
                    QuestionContent.Purpose.BODY,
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
                    QuestionContent.Purpose.ANSWER,
                    "answer.pdf",
                    "application/pdf",
                    "%PDF-1.4\nreference".getBytes())
                .id();
        var tree = (com.fasterxml.jackson.databind.node.ObjectNode) json.valueToTree(content);
        ((com.fasterxml.jackson.databind.node.ObjectNode) tree.get("body"))
            .putArray("attachments")
            .add(bodyFile);
        ((com.fasterxml.jackson.databind.node.ObjectNode) tree.get("solution"))
            .putArray("attachments")
            .add(answerFile);
        content = json.treeToValue(tree, QuestionContent.class);
      }
      questions.save(org, admin, q.id(), 0, content);
      var c = questions.complete(org, admin, q.id(), 1);
      items.add(
          new SubmittedItem(
              i == 0 ? "s:1" : "t:" + i, c.questionId(), c.versionId(), space, c.refId(), content));
    }
    paper = papers.create(org, admin, "混合卷", id()).id();
    var layout =
        new Structure(
            List.of(),
            List.of(
                new Section(
                    "part",
                    "章节",
                    List.of(
                        new Group("s", Type.SINGLE, 1, n("2.00"), null, null, null, null),
                        new Group("t", Type.TEXT, 2, n("3.00"), null, null, null, null)))));
    snapshot =
        papers.submitSnapshot(org, admin, paper, 0, new Submission("混合卷", layout, items)).id();
    var e =
        exams.create(
            org,
            admin,
            clazz,
            new ExamModel.Config(
                "考试",
                snapshot,
                local(start),
                local(end),
                30,
                List.of(new Coordinate(clazz, studentRole))),
            id());
    var p = exams.preview(org, admin, e.id(), 0);
    exam = exams.publish(org, admin, e.id(), 0, p.digest()).id();
  }

  @Autowired com.lazy.examsystem.exam.service.LearningService learning;
  @Autowired TransactionTemplate transaction;

  @Test
  void personalTestTimeModesCalculateDistinctDeadlines() {
    var opened = local(start);
    var closes = opened.plusMinutes(12);
    var attempt = opened.plusMinutes(5);
    var free = new LearningTest.Settings(LearningTest.Timing.FREE, null, null, null, 2, false, null);
    var scheduled = new LearningTest.Settings(LearningTest.Timing.WINDOW, opened, closes, null, 2, false, null);
    var timed = new LearningTest.Settings(LearningTest.Timing.FROM_START, null, null, 600, 2, false, null);
    var combined = new LearningTest.Settings(LearningTest.Timing.WINDOW_AND_LIMIT, opened, closes, 600, 2, false, null);
    for (var rule : List.of(free, scheduled, timed, combined)) rule.validate();
    assertEquals(attempt.plusMinutes(3), free.deadline(attempt, 180));
    assertEquals(closes, scheduled.deadline(attempt, 180));
    assertEquals(attempt.plusMinutes(10), timed.deadline(attempt, 180));
    assertEquals(closes, combined.deadline(attempt, 180));
    assertEquals(opened.plusMinutes(10), combined.deadline(opened, 180));
    error(400, () -> new LearningTest.Settings(LearningTest.Timing.FROM_START,
        opened, closes, 600, 2, false, null).validate());
    error(400, () -> new LearningTest.Settings(LearningTest.Timing.FREE,
        null, null, null, 1, false, LearningTest.Feedback.AFTER_WINDOW).validate());
  }

  @Test
  void plannedSelfTestResumesCountsAttemptsAndAutomaticallySubmitsSavedAnswers() throws Exception {
    var source = papers.snapshot(org, admin, paper, snapshot).body().items().getFirst().source();
    orgs.learningPolicy(org, admin, new OrganizationService.ManagementContext(root, null),
        db.lock(org).policyRevision(), 60, 120);
    orgs.configure(org, admin, manager, studentRole, Capability.SELF_LEARN, true);
    orgs.configureSpace(org, admin, manager, studentRole, space, 1);
    var pick = new com.lazy.examsystem.exam.service.LearningService.Pick(space, source.refId(), source.versionId(), n("2"));
    var planStart = Instant.parse("2031-06-01T01:00:00Z");
    time.set(planStart.minusSeconds(1));
    String path = "/api/organizations/" + org + "/learning/test-plans";
    var timing = new LearningTest.Settings(LearningTest.Timing.WINDOW_AND_LIMIT, local(planStart),
        local(planStart.plusSeconds(40)), 30, 2, false, LearningTest.Feedback.AFTER_WINDOW);
    var selection = new LearningTest.Selection(List.of(pick), null, "MANUAL", null, null);
    var pupil = httpBasic(db.account(studentAccount).loginKey(), "test-password-123");
    var response = mvc.perform(post(path).with(pupil).contentType("application/json")
            .content(json.writeValueAsString(Map.of("title", "限时测试", "settings", timing, "selection", selection))))
        .andExpect(status().isOk()).andExpect(jsonPath("$.attemptsStarted").value(0))
        .andReturn().getResponse();
    var test = json.readTree(response.getContentAsByteArray()).path("id").asText();
    error(409, () -> learning.openTest(org, studentAccount, test, null));
    error(404, () -> learning.openTest(org, graderAccount, test, null));

    time.set(planStart);
    var combined = new CountDownLatch(1);
    try (var runner = Executors.newVirtualThreadPerTaskExecutor()) {
      var firstRequest = runner.submit(() -> {
        combined.await();
        return learning.openTest(org, studentAccount, test, null);
      });
      var replay = runner.submit(() -> {
        combined.await();
        return learning.openTest(org, studentAccount, test, null);
      });
      combined.countDown();
      var first = firstRequest.get(10, TimeUnit.SECONDS);
      assertEquals(first.id(), replay.get(10, TimeUnit.SECONDS).id());
      assertEquals(local(planStart.plusSeconds(30)), first.answerDeadline());
      assertEquals(1, learning.tests(org, studentAccount, "", 20).items().getFirst().attemptsStarted());
      learning.submit(org, studentAccount, first.id(), 0);
      assertFalse(learning.record(org, studentAccount, first.id()).feedbackAvailable());
      error(409, () -> learning.feedback(org, studentAccount, first.id(), "1"));
      time.set(planStart.plusSeconds(20));

      var second = learning.openTest(org, studentAccount, test, first.id());
      assertNotEquals(first.id(), second.id());
      assertEquals(first.sources(), second.sources());
      assertEquals(local(planStart.plusSeconds(40)), second.answerDeadline());
      var answer = new Answer("a", null, null, null, null, null, null, null);
      learning.save(org, studentAccount, second.id(), 0, Map.of("1", answer));
      assertEquals(answer, learning.session(org, studentAccount, second.id()).answers().get("1"));
      assertNotNull(sql.queryForObject("SELECT saved_answers_json FROM learning_run WHERE id=?", String.class, second.id()));
      assertEquals(second.id(), learning.openTest(org, studentAccount, test, first.id()).id());

      time.set(planStart.plusSeconds(40));
      error(409, () -> learning.save(org, studentAccount, second.id(), 1, Map.of()));
      learningSweep.closeDue();
      assertNotNull(sql.queryForObject("SELECT finished_at FROM learning_run WHERE id=?", LocalDateTime.class, second.id()));
      var closed = learning.record(org, studentAccount, second.id());
      assertTrue(closed.autoSubmitted());
      assertEquals(second.answerDeadline(), closed.finishedAt());
      assertEquals(0, n("2").compareTo(closed.total()));
      assertEquals("a", learning.feedback(org, studentAccount, first.id(), "1").solution().optionId());
      assertTrue(learning.session(org, studentAccount, second.id()).record().feedbackAvailable());
      error(409, () -> learning.openTest(org, studentAccount, test, second.id()));
      learning.delete(org, studentAccount, second.id());
      error(409, () -> learning.openTest(org, studentAccount, test, second.id()));
    }
  }

  @Test
  void selfTestChecksSourceAndCreationPermissionAndExpiresScoreIndependently() {
    var src = papers.snapshot(org, admin, paper, snapshot).body().items().getFirst().source();
    var picks =
        List.of(
            new com.lazy.examsystem.exam.service.LearningService.Pick(
                space, src.refId(), src.versionId(), n("2")));
    orgs.learningPolicy(
        org,
        admin,
        new OrganizationService.ManagementContext(root, null),
        db.lock(org).policyRevision(),
        60,
        120);
    assertThrows(DomainException.class, () -> learning.start(org, studentAccount, picks));
    orgs.configure(org, admin, manager, studentRole, Capability.SELF_LEARN, true);
    assertThrows(DomainException.class, () -> learning.start(org, studentAccount, picks));
    orgs.configureSpace(org, admin, manager, studentRole, space, 1);
    var id = learning.start(org, studentAccount, picks).record().id();
    var lost = learning.start(org, studentAccount, picks).record().id();
    var version = questions.read(org, admin, space, src.refId(), src.versionId(), false);
    questions.state(org, admin, space, src.refId(), version.questionRevision(), "RETIRED");
    error(409, () -> learning.start(org, studentAccount, picks));
    error(409, () -> learning.practice(org, studentAccount, picks.getFirst()));
    assertThrows(DomainException.class, () -> learning.record(org, graderAccount, id));
    var changes = Map.of("1", new Answer("a", null, null, null, null, null, null, null));
    transaction.executeWithoutResult(status -> {
      assertEquals(1, learning.save(org, studentAccount, id, 0, changes).revision());
      assertEquals(changes, learning.session(org, studentAccount, id).answers());
      assertEquals(2, learning.save(org, studentAccount, id, 1, Map.of()).revision());
      status.setRollbackOnly();
    });
    var restored = learning.session(org, studentAccount, id);
    assertEquals(0, restored.record().revision());
    assertTrue(restored.answers().isEmpty());
    var rev = learning.save(org, studentAccount, id, 0, changes).revision();
    orgs.configure(org, admin, manager, studentRole, Capability.SELF_LEARN, false);
    var graded = learning.submit(org, studentAccount, id, rev);
    assertEquals(0, n("2").compareTo(graded.total()));
    assertEquals(graded, learning.submit(org, studentAccount, id, rev));
    assertEquals("a", learning.feedback(org, studentAccount, id, "1").solution().optionId());
    orgs.configureSpace(org, admin, manager, studentRole, space, null);
    assertEquals(
        "UNAVAILABLE", learning.submit(org, studentAccount, lost, 0).marks().getFirst().method());
    assertThrows(DomainException.class, () -> learning.feedback(org, studentAccount, id, "1"));
    time.set(base.plusSeconds(60));
    assertFalse(learning.record(org, studentAccount, id).detailsAvailable());
    assertNotNull(learning.record(org, studentAccount, id).total());
    time.set(base.plusSeconds(120));
    assertNull(learning.record(org, studentAccount, id).total());
    learning.purge();
    assertEquals(1, learning.record(org, studentAccount, id).sources().size());
  }

  @Test
  void notebookKeepsOriginalAnswersButRechecksReferenceRightsAndAccountOwnership() throws Exception {
    var source = papers.snapshot(org, admin, paper, snapshot).body().items().getFirst().source();
    orgs.learningPolicy(org, admin, new OrganizationService.ManagementContext(root, null),
        db.lock(org).policyRevision(), 60, 120);
    orgs.configure(org, admin, manager, studentRole, Capability.SELF_LEARN, true);
    orgs.configureSpace(org, admin, manager, studentRole, space, 1);
    var pick = new com.lazy.examsystem.exam.service.LearningService.Pick(space, source.refId(), source.versionId(), n("2"));
    String first = learning.practice(org, studentAccount, pick).record().id();
    String second = learning.start(org, studentAccount, List.of(pick, pick), null, ExtraQuestionStrategies.ID, null, null)
        .record().id();
    error(409, () -> notebook.mark(org, studentAccount, Source.LEARNING, first, null, "1"));
    var wrong = new Answer("b", null, null, null, null, null, null, null);
    learning.save(org, studentAccount, first, 0, Map.of("1", wrong));
    learning.submit(org, studentAccount, first, 1);
    learning.submit(org, studentAccount, second, 0);

    String path = "/api/organizations/" + org + "/learning/wrong-questions";
    var pupil = httpBasic(db.account(studentAccount).loginKey(), "test-password-123");
    var other = httpBasic(db.account(graderAccount).loginKey(), "test-password-123");
    var request = json.writeValueAsString(Map.of("source", "LEARNING", "activityId", first, "position", "1"));
    var response = mvc.perform(post(path).with(pupil).contentType("application/json").content(request))
        .andExpect(status().isOk()).andReturn().getResponse();
    String record = json.readTree(response.getContentAsByteArray()).get("id").asText();
    String detail = path + "/" + record;
    mvc.perform(get(detail).with(pupil)).andExpect(status().isOk())
        .andExpect(jsonPath("$.answer.optionId").value("b"))
        .andExpect(jsonPath("$.reference.versionId").value(source.versionId()))
        .andExpect(jsonPath("$.reference.refId").value(source.refId()))
        .andExpect(jsonPath("$.reference.content").doesNotExist());
    mvc.perform(patch(detail + "/note").with(pupil).contentType("application/json")
            .content("{\"revision\":0,\"note\":\"订正记录\"}"))
        .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(1));
    mvc.perform(patch(detail + "/note").with(pupil).contentType("application/json")
            .content("{\"revision\":0,\"note\":\"旧表单\"}"))
        .andExpect(status().isConflict());
    mvc.perform(post(path).with(pupil).contentType("application/json").content(request))
        .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(record))
        .andExpect(jsonPath("$.note").value("订正记录"));
    var another = notebook.mark(org, studentAccount, Source.LEARNING, second, null, "1");
    assertNotEquals(record, another.id());
    var blank = notebook.detail(org, studentAccount, another.id());
    assertTrue(blank.answerAvailable());
    assertNull(blank.answer());
    assertEquals(1, notebook.list(org, studentAccount, "", 1).items().size());
    assertNotNull(notebook.list(org, studentAccount, "", 1).nextCursor());

    mvc.perform(get("/api/organizations/" + org + "/learning/selection-strategies").with(pupil))
        .andExpect(status().isOk()).andExpect(jsonPath("$.learning[0].id").value("MANUAL"))
        .andExpect(jsonPath("$.learning[?(@.id == 'ORIGINAL_VERSION')].pool").value(contains("WRONG_QUESTIONS")))
        .andExpect(jsonPath("$.learning[?(@.id == 'WRONG_QUESTION_RATIO')].pool").value(contains("MIXED")))
        .andExpect(jsonPath("$.learning[?(@.id == 'TEST_SELECTION')].pool").value(contains("MANUAL")))
        .andExpect(jsonPath("$.quiz[1].id").value(ExtraQuestionStrategies.ID))
        .andExpect(jsonPath("$.paper[1].id").value(ExtraQuestionStrategies.ID));
    mvc.perform(post(detail + "/retry").with(other).contentType("application/json").content("{}"))
        .andExpect(status().isNotFound());
    mvc.perform(post(detail + "/retry").with(pupil).contentType("application/json")
            .content("{\"selectionStrategy\":\"UNKNOWN\"}"))
        .andExpect(status().isBadRequest());
    var responseRetry = mvc.perform(post(detail + "/retry").with(pupil).contentType("application/json").content("{}"))
        .andExpect(status().isOk()).andExpect(jsonPath("$.record.state").value("ACTIVE"))
        .andExpect(jsonPath("$.record.sources[0].versionId").value(source.versionId()))
        .andExpect(jsonPath("$.answers").isEmpty()).andReturn().getResponse();
    String retry = json.readTree(responseRetry.getContentAsByteArray()).path("record").path("id").asText();
    assertNotEquals(first, retry);
    var retried = learning.submit(org, studentAccount, retry, 0);
    assertEquals(0, retried.maximum().compareTo(n("2")));
    var alternate = notebook.retry(org, studentAccount, record, ExtraQuestionStrategies.WRONG_ID);
    assertEquals(0, learning.submit(org, studentAccount, alternate.record().id(), 0).maximum().compareTo(BigDecimal.TEN));
    learning.delete(org, studentAccount, alternate.record().id());
    var otherSource = papers.snapshot(org, admin, paper, snapshot).body().items().get(1).source();
    var regular = new com.lazy.examsystem.exam.service.LearningService.Pick(
        space, otherSource.refId(), otherSource.versionId(), n("3"));
    String startSelfTest = "/api/organizations/" + org + "/learning/self-tests";
    var mixed = Map.of("selectionStrategy", "WRONG_QUESTION_RATIO", "questionCount", 2,
        "wrongPercent", 50, "items", List.of(pick, regular), "wrongQuestionIds", List.of(record, another.id()));
    mvc.perform(post(startSelfTest).with(pupil).contentType("application/json").content(json.writeValueAsString(mixed)))
        .andExpect(status().isOk()).andExpect(jsonPath("$.record.mode").value("SELF_TEST"))
        .andExpect(jsonPath("$.record.sources.length()").value(2))
        .andExpect(jsonPath("$.record.sources[*].versionId").value(
            containsInAnyOrder(source.versionId(), otherSource.versionId())))
        .andExpect(jsonPath("$.answers").isEmpty());
    var insufficient = Map.of("selectionStrategy", "WRONG_QUESTION_RATIO", "questionCount", 3,
        "wrongPercent", 50, "items", List.of(regular), "wrongQuestionIds", List.of(record, another.id()));
    mvc.perform(post(startSelfTest).with(pupil).contentType("application/json").content(json.writeValueAsString(insufficient)))
        .andExpect(status().isUnprocessableEntity());
    orgs.configureSpace(org, admin, manager, studentRole, space, null);
    mvc.perform(post(detail + "/retry").with(pupil).contentType("application/json").content("{}"))
        .andExpect(status().isNotFound());
    time.set(base.plusSeconds(121));
    learning.purge();
    mvc.perform(get(detail).with(pupil)).andExpect(status().isOk())
        .andExpect(jsonPath("$.reference").doesNotExist())
        .andExpect(jsonPath("$.answer.optionId").value("b"))
        .andExpect(jsonPath("$.record.note").value("订正记录"));
    mvc.perform(get(detail).with(other)).andExpect(status().isNotFound());
    mvc.perform(delete(detail).with(other)).andExpect(status().isNotFound());
    mvc.perform(delete(detail).with(pupil)).andExpect(status().isNoContent());
    mvc.perform(get(detail).with(pupil)).andExpect(status().isNotFound());
  }

  @Test
  void notebookExamCapturesOnlyOpenOwnerResultsAndHonorsDetailPolicyChanges() {
    finish();
    error(403, () -> notebook.mark(org, studentAccount, Source.EXAM, exam, null, "t:1"));
    time.set(end);
    grades.policy(org, admin, exam, 0, "SCORE");
    error(404, () -> notebook.mark(org, graderAccount, Source.EXAM, exam, null, "t:1"));
    var scoreOnly = notebook.mark(org, studentAccount, Source.EXAM, exam, null, "t:1");
    assertFalse(notebook.detail(org, studentAccount, scoreOnly.id()).answerAvailable());
    grades.policy(org, admin, exam, 1, "DETAILS");
    var detailed = notebook.mark(org, studentAccount, Source.EXAM, exam, null, "t:1");
    assertEquals(scoreOnly.id(), detailed.id());
    assertEquals("回答一", notebook.detail(org, studentAccount, detailed.id()).answer().text());
    grades.policy(org, admin, exam, 2, "SCORE");
    assertNull(notebook.detail(org, studentAccount, detailed.id()).answer());
  }

  LocalDateTime local(Instant t) {
    return LocalDateTime.ofInstant(t, ZoneOffset.UTC);
  }

  Answer text(String s) {
    return new Answer(null, null, null, null, s, null, null, null);
  }

  void processQueuedSubmissions() {
    var processor = new SubmissionProcessor(queue, attempts, time, 3);
    queue.due(LocalDateTime.ofInstant(time.instant(), ZoneOffset.UTC), 32).forEach(processor::process);
  }

  void submit() {
    if (submitted) return;
    time.set(start);
    attempts.start(org, studentAccount, exam);
    attempts.submit(
        org,
        studentAccount,
        exam,
        0,
        Map.of(
            "s:1",
            new Answer("b", null, null, null, null, null, null, null),
            "t:1",
            text("回答一"),
            "t:2",
            text("回答二")));
    submitted = true;
    processQueuedSubmissions();
  }

  View result() {
    submit();
    return grades.results(org, admin, exam, "", 20).items().getFirst();
  }

  TaskView task() {
    var r = result();
    return grades
        .assign(
            org,
            admin,
            exam,
            List.of(new Assign(r.id(), r.revision(), r.assignmentRevision(), grader, "GRADE", "")))
        .getFirst();
  }

  Update update(TaskView task, long revision, List<Score> scores, String reason) {
    return new Update(task.assignmentRevision(), revision, scores, reason);
  }

  List<Score> full() {
    return List.of(
        new Score("t:1", "item", n("2.50"), "不错"), new Score("t:2", "item", n("1.50"), "需要补充"));
  }

  GradingModel.Record finish() {
    var t = task();
    return grades.complete(org, graderAccount, t.id(), update(t, 0, full(), ""));
  }

  void error(int code, Executable f) {
    assertEquals(code, assertThrows(DomainException.class, f).status());
  }

  long count(String table) {
    return sql.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE org_id=?", Long.class, org);
  }

  @Test
  void submittingCreatesOnePartialResultWithPermanentMaxima() {
    var r = result();
    assertEquals("PARTIAL", r.gradingState());
    assertNull(r.totalScore());
    assertEquals(0, r.maxScore().compareTo(n("8")));
    assertEquals(3, r.items().size());
    assertTrue(
        r.items().stream()
            .allMatch(i -> space.equals(i.sourceSpaceId()) && i.sourceRefId() != null));
    assertEquals(0, r.items().getFirst().earnedScore().signum());
    assertNull(r.items().get(1).earnedScore());
    assertEquals(1, count("exam_result"));
    attempts.current(org, studentAccount, exam);
    assertEquals(1, count("exam_result"));
  }

  @Test
  void emptySubmissionIsAutomaticFinalZero() {
    time.set(start);
    attempts.start(org, studentAccount, exam);
    attempts.submit(org, studentAccount, exam, 0, Map.of());
    processQueuedSubmissions();
    var r = grades.results(org, admin, exam, "", 20).items().getFirst();
    assertEquals("FINAL", r.gradingState());
    assertEquals("NORMAL", r.outcome());
    assertEquals(0, r.totalScore().signum());
  }

  @Test
  void acceptedSubmissionSurvivesFailedWorkerAndCutoff() {
    time.set(start);
    attempts.start(org, studentAccount, exam);
    var finalAnswer = Map.of("t:1", text("最后一份答案"));
    var receipt = attempts.submit(org, studentAccount, exam, 0, finalAnswer);
    assertTrue(receipt.accepted());
    assertEquals(1, count("exam_submission_job"));
    assertEquals(0, count("exam_result"));

    String standards =
        sql.queryForObject(
            "SELECT answers_json FROM paper_snapshot WHERE org_id=? AND id=?",
            String.class,
            org,
            snapshot);
    sql.update(
        "UPDATE paper_snapshot SET answers_json='{}' WHERE org_id=? AND id=?", org, snapshot);
    processQueuedSubmissions();
    assertEquals(1, count("exam_submission_job"));
    assertEquals(0, count("exam_result"));
    assertTrue(queue.due(LocalDateTime.ofInstant(start, ZoneOffset.UTC), 32).isEmpty());

    time.set(end);
    new AttemptSweep(adb, attempts, time).run();
    assertEquals("SUBMITTED", attempts.current(org, studentAccount, exam).attempt().state());
    assertTrue(attempts.submit(org, studentAccount, exam, 0, finalAnswer).accepted());
    assertEquals(1, count("exam_submission_job"));
    assertEquals(0, count("exam_result"));

    sql.update(
        "UPDATE paper_snapshot SET answers_json=? WHERE org_id=? AND id=?",
        standards,
        org,
        snapshot);
    var ready = queue.due(LocalDateTime.ofInstant(end, ZoneOffset.UTC), 32).getFirst();
    assertEquals(1, ready.failures());
    long resourceCount = count("resource");
    // 成绩写入失败时，成绩资源登记与队列确认都应回滚。
    sql.execute(
        "ALTER TABLE exam_result ADD CONSTRAINT test_result_insert_failure CHECK (exam_id <> '"
            + exam
            + "')");
    try {
      processQueuedSubmissions();
      assertEquals(1, count("exam_submission_job"));
      assertEquals(0, count("exam_result"));
      assertEquals(resourceCount, count("resource"));
    } finally {
      sql.execute("ALTER TABLE exam_result DROP CONSTRAINT test_result_insert_failure");
    }
    time.set(end.plusSeconds(3));
    processQueuedSubmissions();
    attempts.finishSubmission(ready);
    assertEquals(0, count("exam_submission_job"));
    assertEquals(1, count("exam_result"));
    var result = grades.results(org, admin, exam, "", 20).items().getFirst();
    assertEquals(
        "最后一份答案", grades.ownerWork(org, admin, exam, result.id()).answers().get("t:1").text());
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  @ExtendWith(OutputCaptureExtension.class)
  void retriesStopAndOwnerCanRecoverFromThePersistentQueue(boolean tracedSubmission, CapturedOutput output)
      throws Exception {
    time.set(start);
    attempts.start(org, studentAccount, exam);
    String submissionId = tracedSubmission ? UUID.randomUUID().toString() : null;
    AttemptModel.View sealed;
    try (var trace = new RequestTrace(submissionId)) {
      sealed = attempts.submit(org, studentAccount, exam, 0, Map.of()).attempt();
    }
    var first = queue.due(LocalDateTime.ofInstant(start, ZoneOffset.UTC), 32).getFirst();
    assertEquals(sealed.revision(), first.attemptRevision());
    assertEquals(submissionId, first.requestId());
    String standards = sql.queryForObject(
        "SELECT answers_json FROM paper_snapshot WHERE org_id=? AND id=?", String.class, org, snapshot);
    sql.update("UPDATE paper_snapshot SET answers_json='{}' WHERE org_id=? AND id=?", org, snapshot);
    var processor = new SubmissionProcessor(queue, attempts, time, 1);
    processor.process(first);
    time.set(start.plusSeconds(2));
    var secondTry = queue.due(LocalDateTime.ofInstant(time.instant(), ZoneOffset.UTC), 32).getFirst();
    processor.process(secondTry);
    time.set(start.plusSeconds(10));
    assertTrue(queue.due(LocalDateTime.ofInstant(time.instant(), ZoneOffset.UTC), 32).isEmpty());
    assertEquals(1, count("exam_submission_job"));
    assertEquals(0, count("exam_result"));

    String path = "/api/organizations/" + org + "/exams/" + exam + "/submission-jobs";
    var owner = httpBasic(db.account(admin).loginKey(), "test-password-123");
    var nonOwner = httpBasic(db.account(graderAccount).loginKey(), "test-password-123");
    mvc.perform(get(path + "/failed").with(nonOwner)).andExpect(status().isNotFound());
    mvc.perform(get(path + "/failed").with(owner))
        .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].failures").value(2));
    String recover = path + "/" + sealed.id() + "/recover";
    sql.update("UPDATE paper_snapshot SET answers_json=? WHERE org_id=? AND id=?", standards, org, snapshot);
    mvc.perform(post(recover).with(nonOwner).contentType("application/json").content(json.writeValueAsString(Map.of("recoveryRevision", 0))))
        .andExpect(status().isNotFound());
    var recoveryId = mvc.perform(post(recover).with(owner).contentType("application/json").content(json.writeValueAsString(Map.of("recoveryRevision", 0))))
        .andExpect(status().isNoContent()).andReturn().getResponse().getHeader("X-Request-Id");
    assertNotNull(recoveryId);
    mvc.perform(post(recover).with(owner).contentType("application/json").content(json.writeValueAsString(Map.of("recoveryRevision", 0))))
        .andExpect(status().isConflict());
    processor.process(secondTry); // A replay from before manual recovery cannot finish the new generation.
    assertEquals(0, count("exam_result"));

    try (var worker = new SubmissionWorker(queue, processor, time, 2, 1)) {
      worker.run();
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
      while (count("exam_submission_job") != 0 && System.nanoTime() < deadline) Thread.sleep(25);
      assertEquals(0, count("exam_submission_job"));
    }
    assertEquals(1, count("exam_result"));
    var completion = output.getAll().lines()
        .filter(line -> line.contains("scoring_completed") && line.contains(sealed.id())).findFirst().orElseThrow();
    var event = json.readTree(completion);
    assertEquals(recoveryId, event.path("request_id").asText());
    assertEquals(submissionId, event.path("submission_request_id").asText(null));
  }

  @Test
  void onlyNewerSealedAnswersReplaceAnAutomaticResult() throws Exception {
    time.set(start);
    attempts.start(org, studentAccount, exam);
    var sealed = attempts.submit(org, studentAccount, exam, 0, Map.of()).attempt();
    processQueuedSubmissions();
    var before = grades.results(org, admin, exam, "", 20).items().getFirst();
    assertEquals(0, before.totalScore().signum());

    // Fixture simulates a newer version of the same sealed answer, without a public edit endpoint.
    long newer = sealed.revision() + 1;
    sql.update("UPDATE exam_attempt SET revision=?,answers_json=? WHERE org_id=? AND id=?",
        newer, json.writeValueAsString(Map.of("s:1",
            new Answer("a", null, null, null, null, null, null, null))), org, sealed.id());
    var now = LocalDateTime.ofInstant(time.instant(), ZoneOffset.UTC);
    queue.enqueue(org, sealed.id(), newer, now);
    processQueuedSubmissions();
    var updated = grades.results(org, admin, exam, "", 20).items().getFirst();
    assertEquals(before.id(), updated.id());
    assertTrue(updated.totalScore().signum() > 0);
    assertEquals(before.revision() + 1, updated.revision());

    queue.enqueue(org, sealed.id(), newer, now);
    processQueuedSubmissions();
    assertEquals(updated, grades.results(org, admin, exam, "", 20).items().getFirst());

    // Once human grading owns the result, a newer answer revision cannot overwrite it.
    gdb.assign(org, updated.id(), updated.assignmentRevision(), null);
    sql.update("UPDATE exam_attempt SET revision=?,answers_json='{}' WHERE org_id=? AND id=?",
        newer + 1, org, sealed.id());
    queue.enqueue(org, sealed.id(), newer + 1, now);
    processQueuedSubmissions();
    var kept = grades.results(org, admin, exam, "", 20).items().getFirst();
    assertEquals(updated.totalScore(), kept.totalScore());
    assertEquals(updated.revision(), kept.revision());
    assertEquals(0, count("exam_submission_job"));
  }

  @Test
  void absentProducesSeparateOutcomeAndNoFakeAttempt() {
    time.set(end);
    assertTrue(grades.results(org, admin, exam, "", 20).items().isEmpty());
    new AttemptSweep(adb, attempts, time).run();
    var r = grades.results(org, admin, exam, "", 20).items().getFirst();
    assertEquals("ABSENT", r.outcome());
    assertNull(r.totalScore());
    assertEquals(0, count("exam_attempt"));
    assertEquals(3, r.items().size());
  }

  private com.lazy.examsystem.exam.service.ClassroomQuizService.Publish classroomQuiz(
      Instant closes) {
    return new com.lazy.examsystem.exam.service.ClassroomQuizService.Publish(
        root,
        snapshot,
        "课堂小测",
        LocalDateTime.ofInstant(start, ZoneOffset.UTC),
        LocalDateTime.ofInstant(closes, ZoneOffset.UTC),
        5,
        1,
        2,
        false,
        List.of(new com.lazy.examsystem.common.permission.PeopleSelector.Coordinate(clazz, studentRole)));
  }

  @Test
  void classroomQuizFreezesDescendantAssignmentAndLimitsAttempts() throws Exception {
    var owner = httpBasic(db.account(admin).loginKey(), "test-password-123");
    var pupil = httpBasic(db.account(studentAccount).loginKey(), "test-password-123");
    String path = "/api/organizations/" + org + "/layer-tasks/quizzes";
    var payload = (com.fasterxml.jackson.databind.node.ObjectNode) json.valueToTree(classroomQuiz(end));
    payload.put("selectionStrategy", ExtraQuestionStrategies.ID);
    String input = json.writeValueAsString(payload);
    mvc.perform(
            post(path)
                .with(pupil)
                .header("Idempotency-Key", "classroom-quiz")
                .contentType("application/json")
                .content(input))
        .andExpect(status().isForbidden());
    var created =
        mvc.perform(
                post(path)
                    .with(owner)
                    .header("Idempotency-Key", "classroom-quiz")
                    .contentType("application/json")
                    .content(input))
            .andExpect(status().isOk())
            .andReturn();
    var createdQuiz = json.readTree(created.getResponse().getContentAsString());
    assertEquals(ExtraQuestionStrategies.ID, createdQuiz.get("selectionStrategy").asText());
    String quiz = createdQuiz.get("id").asText();
    mvc.perform(
            post(path)
                .with(owner)
                .header("Idempotency-Key", "classroom-quiz")
                .contentType("application/json")
                .content(input))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(quiz));
    orgs.appointment(org, admin, manager, studentRole, student, false);
    assertFalse((boolean) orgs.permissions(org, studentAccount, clazz, null).get("SELF_LEARN"));
    time.set(start);
    var first = quizzes.start(org, studentAccount, quiz, null).attempt();
    assertEquals(first.id(), quizzes.start(org, studentAccount, quiz, null).attempt().id());
    error(404, () -> quizzes.current(org, secondAccount, quiz, first.id()));
    mvc.perform(get(path + "/" + quiz + "/attempts/" + first.id() + "/paper").with(pupil))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].content.type").value("SINGLE"))
        .andExpect(jsonPath("$.items[0].content.solution").doesNotExist());
    var answer = Map.of("s:1", new Answer("a", null, null, null, null, null, null, null));
    assertTrue(quizzes.write(org, studentAccount, quiz, first.id(), 0, answer, false).accepted());
    assertEquals(
        "a",
        quizzes
            .current(org, studentAccount, quiz, first.id())
            .attempt()
            .answers()
            .get("s:1")
            .optionId());
    assertTrue(quizzes.write(org, studentAccount, quiz, first.id(), 1, Map.of(), true).accepted());
    assertTrue(quizzes.write(org, studentAccount, quiz, first.id(), 1, Map.of(), true).accepted());
    var second = quizzes.start(org, studentAccount, quiz, first.id()).attempt();
    assertNotEquals(first.id(), second.id());
    assertEquals(second.id(), quizzes.start(org, studentAccount, quiz, first.id()).attempt().id());
    assertTrue(quizzes.write(org, studentAccount, quiz, second.id(), 0, Map.of(), true).accepted());
    error(409, () -> quizzes.start(org, studentAccount, quiz, second.id()));
    var participant = quizzes.roster(org, admin, quiz, "", 20).items().getFirst();
    assertEquals(2, participant.attempts().size());
    assertEquals(0, BigDecimal.ONE.compareTo(participant.attempts().getLast().score()));
    String review = path + "/" + quiz + "/attempts/" + second.id() + "/wrong-items";
    mvc.perform(get(review).with(pupil)).andExpect(status().isConflict());
    time.set(end);
    mvc.perform(get(review).with(pupil)).andExpect(status().isOk())
        .andExpect(jsonPath("$[0].position").value("s:1"));
    error(409, () -> notebook.mark(org, studentAccount, Source.QUIZ, quiz, first.id(), "s:1"));
    error(404, () -> notebook.mark(org, graderAccount, Source.QUIZ, quiz, second.id(), "s:1"));
    var saved = notebook.mark(org, studentAccount, Source.QUIZ, quiz, second.id(), "s:1");
    var detail = notebook.detail(org, studentAccount, saved.id());
    assertTrue(detail.answerAvailable());
    assertNull(detail.answer());
  }

  @Test
  void classroomQuizDeadlineExtensionKeepsSavedAnswersForAutomaticSubmission() {
    var closes = start.plusSeconds(60);
    String quiz = quizzes.publish(org, admin, classroomQuiz(closes), "classroom-deadline").id();
    time.set(start);
    var attempt = quizzes.start(org, studentAccount, quiz, null).attempt();
    var extended = LocalDateTime.ofInstant(closes.plusSeconds(60), ZoneOffset.UTC);
    error(403, () -> quizzes.extend(org, studentAccount, quiz, student, 0, extended, "延长"));
    quizzes.extend(org, admin, quiz, student, 0, extended, "教室断网");
    assertEquals(
        extended, quizzes.current(org, studentAccount, quiz, attempt.id()).attempt().deadlineAt());
    var answer = Map.of("s:1", new Answer("a", null, null, null, null, null, null, null));
    assertTrue(quizzes.write(org, studentAccount, quiz, attempt.id(), 0, answer, false).accepted());
    time.set(closes.plusSeconds(60));
    assertFalse(
        quizzes
            .write(
                org,
                studentAccount,
                quiz,
                attempt.id(),
                1,
                Collections.singletonMap("s:1", null),
                true)
            .accepted());
    var result = quizzes.mine(org, studentAccount, "", 20).items().getFirst().attempts().getFirst();
    assertEquals("AUTO_SUBMITTED", result.state());
    assertEquals(0, BigDecimal.ONE.compareTo(result.score()));
    error(409, () -> quizzes.extend(org, admin, quiz, student, 1, extended.plusMinutes(1), "迟到"));
  }

  @Test
  void expiredAttemptIsAutoGradedInSameReconciliation() {
    time.set(start);
    var a = attempts.start(org, studentAccount, exam).attempt();
    attempts.save(org, studentAccount, exam, 0, Map.of("t:1", text("回答")));
    time.set(a.deadlineAt().toInstant(ZoneOffset.UTC));
    attempts.current(org, studentAccount, exam);
    assertEquals(1, count("exam_result"));
    assertEquals(
        "PARTIAL", grades.results(org, admin, exam, "", 20).items().getFirst().gradingState());
  }

  @Test
  void candidateCoordinatesUseInheritedMembershipAndCurrentGradeQualification() {
    var r = result();
    var cs = grades.candidates(org, admin, exam, List.of(new Coordinate(clazz, teachers)), r.id());
    assertEquals(
        Set.of(grader, second),
        new HashSet<>(cs.stream().map(PeopleSelector.Person::memberId).toList()));
    orgs.configure(org, admin, manager, teachers, Capability.GRADE, false);
    assertTrue(
        grades
            .candidates(org, admin, exam, List.of(new Coordinate(clazz, teachers)), r.id())
            .isEmpty());
  }

  @Test
  void outsideBranchGradeCannotBeUsedInsideClass() {
    var r = result();
    String branch = orgs.addNode(org, admin, manager, year, "二班").id();
    String outside = account();
    var m = member(outside, "外班阅卷");
    var role = orgs.addRole(org, admin, manager, branch, null, "教师");
    orgs.configure(org, admin, manager, role.id(), Capability.GRADE, true);
    orgs.appointment(org, admin, manager, role.id(), m.id(), true);
    orgs.nodeMembership(org, admin, manager, clazz, m.id(), true);
    assertEquals(true, orgs.permissions(org, outside, branch, null).get("GRADE"));
    assertEquals(false, orgs.permissions(org, outside, clazz, null).get("GRADE"));
    error(
        404,
        () ->
            grades.assign(
                org, admin, exam, List.of(new Assign(r.id(), 0, 0, m.id(), "GRADE", ""))));
  }

  @Test
  void gradersCannotBeAssignedTheirOwnPaper() {
    var r = result();
    orgs.appointment(org, admin, manager, teachers, student, true);
    error(
        404,
        () ->
            grades.assign(
                org, admin, exam, List.of(new Assign(r.id(), 0, 0, student, "GRADE", ""))));
    assertTrue(
        grades
            .candidates(org, admin, exam, List.of(new Coordinate(clazz, teachers)), r.id())
            .stream()
            .noneMatch(p -> p.memberId().equals(student)));
  }

  @Test
  void assignmentBatchIsAllOrNothing() {
    var r = result();
    error(
        404,
        () ->
            grades.assign(
                org,
                admin,
                exam,
                List.of(
                    new Assign(r.id(), 0, 0, grader, "GRADE", ""),
                    new Assign(id(), 0, 0, second, "GRADE", ""))));
    assertEquals(0, count("grading_task"));
    assertNull(grades.result(org, admin, exam, r.id()).activeTaskId());
  }

  @Test
  void graderCanSeeOnlyActualAssignedTaskAndFrozenReference() {
    var t = task();
    var w = grades.work(org, graderAccount, t.id());
    assertEquals("REFERENCE-SECRET", w.references().get("t:1").analysis());
    assertEquals("回答一", w.answers().get("t:1").text());
    error(404, () -> grades.work(org, secondAccount, t.id()));
    error(404, () -> grades.results(org, graderAccount, exam, "", 20));
  }

  @Test
  void originalQuestionPermissionsAreNotNeededForAssignedGrading() {
    var t = task();
    orgs.configureSpace(org, admin, manager, manager, space, 0);
    sql.update("UPDATE resource SET available=FALSE WHERE org_id=? AND type='QUESTION'", org);
    assertNotNull(grades.work(org, graderAccount, t.id()));
    assertNotNull(grades.complete(org, graderAccount, t.id(), update(t, 0, full(), "")));
  }

  @Test
  void reassignmentInvalidatesOldPageEvenWhenResultRevisionDidNotChange() {
    var t = task();
    var r = grades.result(org, admin, exam, t.resultId());
    assertEquals(0, r.revision());
    var newer =
        grades
            .assign(org, admin, exam, List.of(new Assign(r.id(), 0, 1, second, "GRADE", "换人")))
            .getFirst();
    error(409, () -> grades.save(org, graderAccount, t.id(), update(t, 0, full(), "")));
    assertEquals(0, grades.work(org, secondAccount, newer.id()).result().revision());
  }

  @Test
  void partialSaveRequiresFinalConfirmationAndKeepsScoresAcrossReassignment() {
    var t = task();
    var saved = grades.save(org, graderAccount, t.id(), update(t, 0, full(), ""));
    assertEquals("PARTIAL", saved.gradingState());
    assertNull(saved.totalScore());
    assertEquals(0, count("grading_record"));
    var newer =
        grades
            .assign(org, admin, exam, List.of(new Assign(saved.id(), 1, 1, second, "GRADE", "接手")))
            .getFirst();
    var rec = grades.complete(org, secondAccount, newer.id(), update(newer, 1, List.of(), ""));
    assertEquals(2, rec.submittedResultRevision());
    assertEquals(0, grades.result(org, admin, exam, saved.id()).totalScore().compareTo(n("4")));
  }

  @Test
  void incompleteCompletionAndInvalidScoresRollBack() {
    var t = task();
    error(
        422,
        () ->
            grades.complete(
                org, graderAccount, t.id(), update(t, 0, List.of(full().getFirst()), "")));
    error(
        400,
        () ->
            grades.complete(
                org,
                graderAccount,
                t.id(),
                update(t, 0, List.of(new Score("t:1", "item", n("3.01"), "")), "")));
    error(
        400,
        () ->
            grades.complete(
                org,
                graderAccount,
                t.id(),
                update(t, 0, List.of(new Score("unknown", "item", n("1"), "")), "")));
    assertEquals(0, count("score_change"));
    assertEquals(0, grades.work(org, graderAccount, t.id()).result().revision());
  }

  @Test
  void completeCreatesImmutableRecordAndExactRetryIsIdempotent() {
    var t = task();
    var req = update(t, 0, full(), "");
    var rec = grades.complete(org, graderAccount, t.id(), req);
    assertEquals(rec, grades.complete(org, graderAccount, t.id(), req));
    assertEquals(1, count("grading_record"));
    assertEquals(2, count("score_change"));
    assertEquals("FINAL", grades.recordResult(org, graderAccount, rec.id()).gradingState());
    error(409, () -> grades.work(org, graderAccount, t.id()));
    error(409, () -> grades.complete(org, graderAccount, t.id(), update(t, 0, full(), "不同请求")));
  }

  @Test
  void gradeRevocationBlocksWritingButPreservesMinimalCompletedRecords() {
    var rec = finish();
    orgs.configure(org, admin, manager, teachers, Capability.GRADE, false);
    assertEquals(rec.id(), grades.records(org, graderAccount, "", 20).items().getFirst().id());
    error(403, () -> grades.recordResult(org, graderAccount, rec.id()));
  }

  @Test
  void losingMembershipOrGradeBlocksActiveTask() {
    var t = task();
    orgs.nodeMembership(org, admin, manager, clazz, grader, false);
    error(403, () -> grades.work(org, graderAccount, t.id()));
    error(403, () -> grades.complete(org, graderAccount, t.id(), update(t, 0, full(), "")));
  }

  @Test
  void correctionKeepsResultIdAndOldRecordPointsToLatestResult() {
    var rec = finish();
    var old = grades.result(org, admin, exam, rec.resultId());
    var t =
        grades
            .assign(
                org,
                admin,
                exam,
                List.of(
                    new Assign(
                        old.id(),
                        old.revision(),
                        old.assignmentRevision(),
                        second,
                        "CORRECTION",
                        "反馈错改")))
            .getFirst();
    var changes = List.of(new Score("t:1", "item", n("3.00"), "更正"));
    error(
        400,
        () -> grades.complete(org, secondAccount, t.id(), update(t, old.revision(), changes, "")));
    var latest =
        grades.complete(org, secondAccount, t.id(), update(t, old.revision(), changes, "核对依据"));
    assertEquals(old.id(), latest.resultId());
    assertTrue(grades.recordResult(org, graderAccount, rec.id()).corrected());
    assertEquals(
        0, grades.recordResult(org, graderAccount, rec.id()).totalScore().compareTo(n("4.50")));
    assertEquals(2, count("grading_record"));
    assertEquals(1, rec.submittedResultRevision());
  }

  @Test
  void correctionDoesNotPartiallyChangeReleasedScores() {
    var rec = finish();
    var r = grades.result(org, admin, exam, rec.resultId());
    var t =
        grades
            .assign(
                org,
                admin,
                exam,
                List.of(
                    new Assign(
                        r.id(), r.revision(), r.assignmentRevision(), grader, "CORRECTION", "复核")))
            .getFirst();
    error(
        409, () -> grades.save(org, graderAccount, t.id(), update(t, r.revision(), full(), "复核")));
    assertEquals(r.revision(), grades.result(org, admin, exam, r.id()).revision());
  }

  @Test
  void changingExistingAutoScoreRequiresReason() {
    var t = task();
    var all = new ArrayList<>(full());
    all.add(new Score("s:1", "item", n("2.00"), "人工更正"));
    error(400, () -> grades.complete(org, graderAccount, t.id(), update(t, 0, all, "")));
    assertNotNull(grades.complete(org, graderAccount, t.id(), update(t, 0, all, "题项评分核对")));
  }

  @Test
  void scoreOnlyAndDetailsAreSeparateAndNoReferenceAnswersLeak() throws Exception {
    finish();
    error(403, () -> grades.personal(org, studentAccount, exam));
    assertEquals(ExamModel.ResultAvailability.NOT_OPEN, exams.myEntry(org, studentAccount, exam).resultAvailability());
    time.set(end);
    assertEquals(ExamModel.ResultAvailability.NOT_OPEN, exams.mine(org, studentAccount, "", 20).items().getFirst().resultAvailability());
    grades.policy(org, admin, exam, 0, "SCORE");
    assertEquals(ExamModel.ResultAvailability.AVAILABLE, exams.mine(org, studentAccount, "", 20).items().getFirst().resultAvailability());
    var score = grades.personal(org, studentAccount, exam);
    assertNull(score.answers());
    assertNull(score.questions());
    assertFalse(attempts.current(org, studentAccount, exam).attempt().answersVisible());
    assertTrue(attempts.current(org, studentAccount, exam).attempt().answers().isEmpty());
    grades.policy(org, admin, exam, 1, "DETAILS");
    var detail = grades.personal(org, studentAccount, exam);
    assertEquals("回答一", detail.answers().get("t:1").text());
    assertEquals(3, detail.questions().size());
    assertFalse(json.writeValueAsString(detail).contains("REFERENCE-SECRET"));
    assertTrue(attempts.current(org, studentAccount, exam).attempt().answersVisible());
  }

  @Test
  void policyCannotReleaseBeforeEndOrExposePendingResults() {
    result();
    error(409, () -> grades.policy(org, admin, exam, 0, "DETAILS"));
    time.set(end);
    grades.policy(org, admin, exam, 0, "SCORE");
    assertEquals(ExamModel.ResultAvailability.PENDING, exams.myEntry(org, studentAccount, exam).resultAvailability());
    error(409, () -> grades.personal(org, studentAccount, exam));
  }

  @Test
  void personalResultIsOwnerBoundAndRequiresCurrentOrganizationMembership() {
    finish();
    time.set(end);
    grades.policy(org, admin, exam, 0, "SCORE");
    error(404, () -> grades.personal(org, graderAccount, exam));
    sql.update("UPDATE org_member SET active=FALSE WHERE org_id=? AND id=?", org, student);
    error(403, () -> grades.personal(org, studentAccount, exam));
  }

  @Test
  void invalidationClosesPersonalAccessAndPreservesTheOriginalScoreAndRecord() throws Exception {
    var record = finish();
    time.set(end);
    grades.policy(org, admin, exam, 0, "SCORE");
    assertEquals(record.resultId(), grades.personal(org, studentAccount, exam).result().id());
    var original = grades.result(org, admin, exam, record.resultId());
    String url = "/api/organizations/" + org + "/exams/" + exam + "/invalidate";
    String payload = json.writeValueAsString(Map.of("revision", 1, "reason", "试卷问题"));
    var owner = httpBasic(db.account(admin).loginKey(), "test-password-123");
    var student = httpBasic(db.account(studentAccount).loginKey(), "test-password-123");
    mvc.perform(post(url).with(student).contentType("application/json").content(payload))
        .andExpect(status().isForbidden());
    mvc.perform(post(url).with(owner).contentType("application/json").content(payload))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("INVALIDATED"))
        .andExpect(jsonPath("$.invalidationReason").value("试卷问题"));
    assertEquals(original, grades.result(org, admin, exam, record.resultId()));
    assertEquals(original, grades.recordResult(org, admin, record.id()));
    assertEquals(ExamModel.ResultAvailability.NOT_OPEN, exams.myEntry(org, studentAccount, exam).resultAvailability());
    error(403, () -> grades.personal(org, studentAccount, exam));
    error(409, () -> grades.policy(org, admin, exam, 1, "DETAILS"));
  }

  @Test
  void historicalOrganizerFindsRecordButCannotReadAfterTakeover() {
    var rec = finish();
    var role =
        db.roles(org).stream()
            .filter(r -> r.nodeId().equals(clazz) && r.name().equals("教务"))
            .findFirst()
            .orElseThrow();
    orgs.appointment(org, admin, manager, role.id(), second, true);
    exams.takeover(org, secondAccount, exam, 1, "交接");
    assertEquals(rec.id(), grades.records(org, admin, "", 20).items().getFirst().id());
    error(403, () -> grades.recordResult(org, admin, rec.id()));
    assertEquals(rec.resultId(), grades.recordResult(org, secondAccount, rec.id()).id());
  }

  @Test
  void concurrentIdenticalCompletionCreatesOneRecord() throws Exception {
    var t = task();
    var req = update(t, 0, full(), "");
    var pool = Executors.newFixedThreadPool(2);
    try {
      var fs =
          pool.invokeAll(
              List.of(
                  () -> grades.complete(org, graderAccount, t.id(), req),
                  () -> grades.complete(org, graderAccount, t.id(), req)));
      assertEquals(fs.get(0).get(), fs.get(1).get());
      assertEquals(1, count("grading_record"));
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void staleResultAndAssignmentRevisionsAreRejected() {
    var t = task();
    grades.save(org, graderAccount, t.id(), update(t, 0, List.of(full().getFirst()), ""));
    error(409, () -> grades.complete(org, graderAccount, t.id(), update(t, 0, full(), "")));
    error(409, () -> grades.save(org, graderAccount, t.id(), new Update(0, 1, full(), "")));
  }

  @Test
  void missingDetailsDoNotDestroyStoredScoreItems() {
    var rec = finish();
    time.set(end);
    grades.policy(org, admin, exam, 0, "SCORE");
    sql.update("UPDATE resource SET available=FALSE WHERE org_id=? AND id=?", org, snapshot);
    assertEquals(
        0, grades.personal(org, studentAccount, exam).result().totalScore().compareTo(n("4")));
    grades.policy(org, admin, exam, 1, "DETAILS");
    error(404, () -> grades.personal(org, studentAccount, exam));
    assertFalse(attempts.current(org, studentAccount, exam).attempt().answersVisible());
  }

  @Test
  void hiddenPersonalReadStillCommitsDeadlineSealingAndResult() {
    time.set(start);
    var a = attempts.start(org, studentAccount, exam).attempt();
    time.set(a.deadlineAt().toInstant(ZoneOffset.UTC));
    error(403, () -> grades.personal(org, studentAccount, exam));
    assertEquals(
        "AUTO_SUBMITTED",
        adb.attempt(
                org,
                sql.queryForObject(
                    "SELECT id FROM exam_candidate WHERE org_id=? AND member_id=?",
                    String.class,
                    org,
                    student))
            .state());
    assertEquals(1, count("exam_result"));
  }

  @Test
  void crossOrganizationTaskAndResultIdsCannotBeUsed() {
    var t = task();
    var otherOrg = orgs.create(platform, "别机构", graderAccount);
    error(404, () -> grades.work(otherOrg.id(), graderAccount, t.id()));
    error(404, () -> grades.result(otherOrg.id(), graderAccount, otherOrg.id(), t.resultId()));
  }

  @Test
  void httpTaskWorkAndCompletionRespectAuthenticatedGrader() throws Exception {
    var t = task();
    String base = "/api/organizations/" + org + "/grading/tasks/" + t.id();
    var auth = httpBasic(db.account(graderAccount).loginKey(), "test-password-123");
    mvc.perform(get(base).with(auth))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.references['t:1'].analysis").value("REFERENCE-SECRET"));
    mvc.perform(
            post(base + "/complete")
                .with(auth)
                .contentType("application/json")
                .content(json.writeValueAsString(update(t, 0, full(), ""))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.submittedResultRevision").value(1));
    mvc.perform(get(base)).andExpect(status().isUnauthorized());
  }

  @Test
  void ownerCanInspectSubmittedWorkAndAssignmentStatusWithoutGradeQualification() {
    var t = task();
    var work = grades.ownerWork(org, admin, exam, t.resultId());
    assertEquals("回答一", work.answers().get("t:1").text());
    assertEquals(
        grader, grades.examTasks(org, admin, exam, "", 20).items().getFirst().graderMemberId());
    error(404, () -> grades.ownerWork(org, secondAccount, exam, t.resultId()));
  }

  @Test
  void taskAndPersonalAttachmentRoutesKeepBodyAndAnswerProjectionsSeparate() throws Exception {
    var t = task();
    assertNotNull(grades.file(org, graderAccount, t.id(), "s:1", answerFile, true));
    grades.complete(org, graderAccount, t.id(), update(t, 0, full(), ""));
    time.set(end);
    grades.policy(org, admin, exam, 0, "SCORE");
    error(403, () -> grades.personalFile(org, studentAccount, exam, "s:1", bodyFile));
    grades.policy(org, admin, exam, 1, "DETAILS");
    assertNotNull(grades.personalFile(org, studentAccount, exam, "s:1", bodyFile));
    error(404, () -> grades.personalFile(org, studentAccount, exam, "s:1", answerFile));
    String url =
        "/api/organizations/" + org + "/exams/" + exam + "/my-result/items/s:1/attachments/";
    var auth = httpBasic(db.account(studentAccount).loginKey(), "test-password-123");
    mvc.perform(get(url + bodyFile + "?answer=true").with(auth)).andExpect(status().isOk());
    mvc.perform(get(url + answerFile + "?answer=true").with(auth)).andExpect(status().isNotFound());
  }

  @Test
  void disabledGraderCannotExecuteAnExistingTask() {
    var t = task();
    sql.update("UPDATE org_member SET active=FALSE WHERE org_id=? AND id=?", org, grader);
    error(403, () -> grades.work(org, graderAccount, t.id()));
    error(403, () -> grades.complete(org, graderAccount, t.id(), update(t, 0, full(), "")));
  }

  @Test
  void gradingReadsDoNotWaitForOrganizationWrites() {
    var task = task();
    try (var reader = Executors.newSingleThreadExecutor()) {
      transaction.executeWithoutResult(status -> {
        assertNotNull(db.lock(org));
        var read = reader.submit(() -> {
          assertEquals(2, grades.candidates(
              org, admin, exam, List.of(new Coordinate(clazz, teachers)), task.resultId()).size());
          assertNotNull(grades.work(org, graderAccount, task.id()));
          assertNotNull(grades.file(org, graderAccount, task.id(), "s:1", answerFile, true));
          assertNotNull(grades.ownerWork(org, admin, exam, task.resultId()));
          return grades.changes(org, admin, exam, task.resultId(), "", 20);
        });
        assertNotNull(assertDoesNotThrow(() -> read.get(5, TimeUnit.SECONDS)));
      });
      var record = grades.complete(org, graderAccount, task.id(), update(task, 0, full(), ""));
      transaction.executeWithoutResult(status -> {
        assertNotNull(db.lock(org));
        var read = reader.submit(() -> grades.recordResult(org, graderAccount, record.id()));
        assertEquals(task.resultId(), assertDoesNotThrow(() -> read.get(5, TimeUnit.SECONDS)).id());
      });
    }
  }

  @Test
  void disablingAnAccountAfterPreviewAlsoBlocksAssignment() {
    var r = result();
    var selected = List.of(new Coordinate(clazz, teachers));
    assertEquals(2, grades.candidates(org, admin, exam, selected, r.id()).size());
    sql.update("UPDATE account SET active=FALSE WHERE id=?", graderAccount);
    assertEquals(List.of(second), grades.candidates(org, admin, exam, selected, r.id()).stream()
        .map(PeopleSelector.Person::memberId).toList());
    error(404, () -> grades.assign(org, admin, exam, List.of(
        new Assign(r.id(), r.revision(), r.assignmentRevision(), grader, "GRADE", ""))));
    assertTrue(grades.examTasks(org, admin, exam, "", 10).items().isEmpty());
  }

  @Test
  void resultPageKeepsGraderNamesAndRejectsUnavailableResources() {
    var assigned = task();
    var expected = grades.result(org, admin, exam, assigned.resultId());
    assertEquals("阅卷甲", expected.activeGraderName());
    assertEquals(List.of(expected), grades.results(org, admin, exam, "", 20).items());
    sql.update("UPDATE resource SET available=FALSE WHERE org_id=? AND id=?", org, assigned.resultId());
    error(404, () -> grades.results(org, admin, exam, "", 20));
  }

  @Test
  void resultReadsCompleteWhileTheOrganizationRowIsLocked() {
    var expected = result();
    try (var reader = Executors.newSingleThreadExecutor()) {
      transaction.executeWithoutResult(status -> {
        assertNotNull(db.lock(org));
        var read = reader.submit(() -> {
          assertEquals(List.of(expected), grades.results(org, admin, exam, "", 20).items());
          return grades.result(org, admin, exam, expected.id());
        });
        assertEquals(expected, assertDoesNotThrow(() -> read.get(5, TimeUnit.SECONDS)));
      });
    }
  }

  @Test
  void sweepBackfillsPreviouslySubmittedAttemptWithoutResult() {
    var r = result();
    sql.update("DELETE FROM exam_result WHERE org_id=? AND id=?", org, r.id());
    sql.update("DELETE FROM resource WHERE org_id=? AND id=?", org, r.id());
    assertTrue(grades.results(org, admin, exam, "", 20).items().isEmpty());
    new AttemptSweep(adb, attempts, time).run();
    assertEquals(1, count("exam_result"));
    assertEquals(
        "PARTIAL", grades.results(org, admin, exam, "", 20).items().getFirst().gradingState());
  }

  @Test
  void invalidationAndGradingRaceKeepsScoresWrittenBeforeInvalidation() throws Exception {
    var t = task();
    time.set(end);
    var pool = Executors.newFixedThreadPool(2);
    try {
      var fs =
          pool.invokeAll(
              List.of(
                  () -> grades.complete(org, graderAccount, t.id(), update(t, 0, full(), "")),
                  () -> exams.invalidate(org, admin, exam, 1, "试卷问题")));
      for (var f : fs) {
        try {
          assertNotNull(f.get());
        } catch (ExecutionException e) {
          assertEquals(409, ((DomainException) e.getCause()).status());
        }
      }
      var r = grades.result(org, admin, exam, t.resultId());
      assertEquals("NORMAL", r.outcome());
      assertEquals("INVALIDATED", exams.myEntry(org, studentAccount, exam).state());
      assertTrue(
          grades.tasks(org, graderAccount, "", 20).items().stream()
              .noneMatch(task -> task.state().equals("ACTIVE")));
      if (gdb.task(org, t.id()).state().equals("COMPLETED")) {
        assertNotNull(r.totalScore());
        assertNull(r.activeTaskId());
      } else {
        assertNull(r.totalScore());
        assertEquals(t.id(), r.activeTaskId());
        error(409, () -> grades.work(org, graderAccount, t.id()));
      }
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void concurrentScoreEditsCannotOverwriteTheSameRevision() throws Exception {
    var t = task();
    var pool = Executors.newFixedThreadPool(2);
    try {
      var fs =
          pool.invokeAll(
              List.of(
                  () ->
                      grades.save(
                          org, graderAccount, t.id(), update(t, 0, List.of(full().get(0)), "")),
                  () ->
                      grades.save(
                          org, graderAccount, t.id(), update(t, 0, List.of(full().get(1)), ""))));
      int won = 0, conflicts = 0;
      for (var f : fs) {
        try {
          assertNotNull(f.get());
          won++;
        } catch (ExecutionException e) {
          assertEquals(409, ((DomainException) e.getCause()).status());
          conflicts++;
        }
      }
      assertEquals(1, won);
      assertEquals(1, conflicts);
      assertEquals(1, count("score_change"));
    } finally {
      pool.shutdownNow();
    }
  }

  @Autowired SpaceMapper archiveSpaces;

  long examRevision() {
    return exams.read(org, admin, exam).revision();
  }

  @Test
  void handoffChecksBothAuthoritiesAndHandsOffOriginalResources() throws Exception {
    var record = finish();
    time.set(end);
    long revision = examRevision();
    grades.policy(org, admin, exam, 0, "DETAILS");
    error(404, () -> grades.archive(org, graderAccount, exam, revision, space));
    String readOnly = orgs.createSpace(org, admin, manager, "只读目标");
    orgs.configureSpace(org, admin, manager, manager, readOnly, 1);
    error(404, () -> grades.archive(org, admin, exam, revision, readOnly));
    var archive = grades.archive(org, admin, exam, revision, space);
    assertEquals(archive, grades.archive(org, admin, exam, revision, space));
    var rosterEntry = grades.archivedRosters(org, admin, space, "", 10).items().getFirst();
    assertEquals(archive.id(), rosterEntry.id());
    assertEquals(archive.spaceId(), rosterEntry.spaceId());
    assertEquals(exam, rosterEntry.examId());
    String resultRef = archiveSpaces.resourceRef(org, space, record.resultId());
    String snapshotRef = archiveSpaces.resourceRef(org, space, snapshot);
    var result = (View) grades.archivedBody(org, admin, space, resultRef);
    assertEquals(record.resultId(), result.id());
    assertEquals(result, grades.archivedResults(org, admin, exam, "", 20).items().getFirst());
    assertFalse(grades.archivedChanges(org, admin, exam, result.id(), "", 20).items().isEmpty());
    error(404, () -> grades.archivedResults(org, graderAccount, exam, "", 20));
    error(404, () -> grades.archivedChanges(org, graderAccount, exam, result.id(), "", 20));
    error(404, () -> grades.result(org, admin, exam, result.id()));
    assertFalse(
        exams
            .list(
                org,
                admin,
                exams.mine(org, studentAccount, "", 10).items().getFirst().contextId(),
                true,
                "",
                20)
            .items()
            .isEmpty());
    String attemptId = gdb.result(org, result.id()).attemptId();
    assertTrue(
        ((Map<?, ?>)
                grades.archivedBody(
                    org, admin, space, archiveSpaces.resourceRef(org, space, attemptId)))
            .containsKey("t:1"));
    assertEquals(
        student,
        grades
            .archivedRoster(org, admin, space, archive.id(), "", 10)
            .items()
            .getFirst()
            .memberId());
    error(404, () -> grades.archivedRoster(org, graderAccount, space, archive.id(), "", 10));
    error(404, () -> grades.archivedBody(org, graderAccount, space, resultRef));
    assertNotNull(grades.archivedFile(org, admin, space, snapshotRef, "s:1", bodyFile));
    error(404, () -> grades.archivedFile(org, graderAccount, space, snapshotRef, "s:1", bodyFile));
    error(404, () -> grades.archivedFile(org, admin, space, snapshotRef, "s:1", answerFile));
    error(409, () -> exams.file(org, admin, exam, "s:1", bodyFile, false));
    error(409, () -> exams.candidates(org, admin, exam, "", 10));
    error(404, () -> grades.ownerWork(org, admin, exam, result.id()));
    assertTrue(grades.records(org, graderAccount, "", 10).items().contains(record));
    error(404, () -> grades.recordResult(org, graderAccount, record.id()));
    assertEquals(record.resultId(), grades.recordResult(org, admin, record.id()).id());
    assertEquals("回答一", grades.personal(org, studentAccount, exam).answers().get("t:1").text());
    assertNotNull(grades.personalFile(org, studentAccount, exam, "s:1", bodyFile));
    error(404, () -> grades.personalFile(org, studentAccount, exam, "s:1", answerFile));
    error(409, () -> attempts.current(org, studentAccount, exam));
    var assignment =
        List.of(
            new Assign(
                result.id(),
                result.revision(),
                result.assignmentRevision(),
                grader,
                "CORRECTION",
                "核查"));
    error(404, () -> grades.assign(org, admin, exam, assignment));
    orgs.configureSpace(org, admin, manager, teachers, space, 1);
    var task = grades.assign(org, admin, exam, assignment).getFirst();
    orgs.configureSpace(org, admin, manager, teachers, space, 0);
    error(404, () -> grades.work(org, graderAccount, task.id()));
    orgs.configureSpace(org, admin, manager, teachers, space, 1);
    var corrected =
        grades.complete(
            org,
            graderAccount,
            task.id(),
            update(task, result.revision(), List.of(new Score("t:1", "item", n("3"), "复核")), "核实"));
    assertEquals(record.resultId(), corrected.resultId());
    assertTrue(grades.recordResult(org, graderAccount, record.id()).corrected());
    sql.update("UPDATE resource SET available=FALSE WHERE id=?", snapshot);
    var score = grades.personal(org, studentAccount, exam);
    assertEquals("SCORE", score.access());
    assertNull(score.answers());
    assertEquals(record.resultId(), score.result().id());
    assertEquals(0, n("4.50").compareTo(score.result().totalScore()));
    error(404, () -> grades.removeRosterReference(org, graderAccount, space, archive.id()));
    grades.removeRosterReference(org, admin, space, archive.id());
    error(404, () -> grades.archivedRoster(org, admin, space, archive.id(), "", 10));
    assertEquals(archive, grades.archive(org, admin, exam, revision, space));
    assertEquals(score.result(), grades.personal(org, studentAccount, exam).result());
    sql.update("DELETE FROM resource_ref WHERE id=?", resultRef);
    assertTrue(grades.archivedResults(org, admin, exam, "", 20).items().isEmpty());
    error(404, () -> grades.archivedChanges(org, admin, exam, result.id(), "", 20));
    assertEquals(score.result(), grades.personal(org, studentAccount, exam).result());
  }

  @Test
  void archiveRejectsUnfinishedGradeAndActiveCorrectionAtomically() {
    var task = task();
    long revision = examRevision();
    error(409, () -> grades.archive(org, admin, exam, revision, space));
    time.set(end);
    error(409, () -> grades.archive(org, admin, exam, revision, space));
    var record = grades.complete(org, graderAccount, task.id(), update(task, 0, full(), ""));
    var result = grades.result(org, admin, exam, record.resultId());
    grades.assign(
        org,
        admin,
        exam,
        List.of(
            new Assign(
                result.id(),
                result.revision(),
                result.assignmentRevision(),
                grader,
                "CORRECTION",
                "核查")));
    error(409, () -> grades.archive(org, admin, exam, revision, space));
    assertNull(archiveSpaces.resourceRef(org, space, result.id()));
    assertEquals("BUSINESS", archiveSpaces.resource(org, result.id()).stage());
  }

  @Test
  void sharedSnapshotWaitsForBothExamsAndActivatesOriginalSnapshot() {
    var other =
        exams.create(
            org,
            admin,
            clazz,
            new ExamModel.Config(
                "后场",
                snapshot,
                local(end),
                local(end.plusSeconds(3600)),
                30,
                List.of(new Coordinate(clazz, studentRole))),
            id());
    exams.publish(org, admin, other.id(), 0, exams.preview(org, admin, other.id(), 0).digest());
    finish();
    time.set(end);
    grades.policy(org, admin, exam, 0, "SCORE");
    grades.archive(org, admin, exam, examRevision(), space);
    assertEquals("SCORE", grades.personal(org, studentAccount, exam).access());
    error(403, () -> grades.personalFile(org, studentAccount, exam, "s:1", bodyFile));
    String ref = archiveSpaces.resourceRef(org, space, snapshot);
    error(404, () -> grades.archivedBody(org, admin, space, ref));
    attempts.start(org, studentAccount, other.id());
    assertNotNull(attempts.paper(org, studentAccount, other.id()));
    time.set(end.plusSeconds(3600));
    grades.archive(org, admin, other.id(), exams.read(org, admin, other.id()).revision(), space);
    assertEquals(ref, archiveSpaces.resourceRef(org, space, snapshot));
    assertNotNull(grades.archivedBody(org, admin, space, ref));
  }

  @Test
  void selfLearnFlagFollowsGrantAndRevocation() {
    assertEquals(false, orgs.permissions(org, studentAccount, clazz, null).get("SELF_LEARN"));
    orgs.configure(org, admin, manager, studentRole, Capability.SELF_LEARN, true);
    assertEquals(true, orgs.permissions(org, studentAccount, clazz, null).get("SELF_LEARN"));
    orgs.configure(org, admin, manager, studentRole, Capability.SELF_LEARN, false);
    assertEquals(false, orgs.permissions(org, studentAccount, clazz, null).get("SELF_LEARN"));
  }

  @Test
  void archiveHttpRequiresOwnerAndPrivateDestination() throws Exception {
    var record = finish();
    time.set(end);
    long revision = examRevision();
    String url = "/api/organizations/" + org + "/exams/" + exam + "/archive";
    String payload = json.writeValueAsString(Map.of("revision", revision, "spaceId", space));
    var owner = httpBasic(db.account(admin).loginKey(), "test-password-123");
    var other = httpBasic(db.account(graderAccount).loginKey(), "test-password-123");
    mvc.perform(post(url).contentType("application/json").content(payload))
        .andExpect(status().isUnauthorized());
    mvc.perform(post(url).with(other).contentType("application/json").content(payload))
        .andExpect(status().isNotFound());
    sql.update("UPDATE space SET public_read=TRUE WHERE id=?", space);
    mvc.perform(post(url).with(owner).contentType("application/json").content(payload))
        .andExpect(status().isConflict());
    sql.update("UPDATE space SET public_read=FALSE WHERE id=?", space);
    mvc.perform(post(url).with(owner).contentType("application/json").content(payload))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.examId").value(exam));
    String resultUrl =
        "/api/organizations/"
            + org
            + "/spaces/"
            + space
            + "/refs/"
            + archiveSpaces.resourceRef(org, space, record.resultId())
            + "/exam-content";
    mvc.perform(get(resultUrl).with(other)).andExpect(status().isNotFound());
    mvc.perform(get(resultUrl).with(owner))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(record.resultId()));
  }

  @Test
  void archivedRecordFollowsCurrentSpaceGrantAfterOrganizerTakeover() {
    var rec = finish();
    var role =
        db.roles(org).stream()
            .filter(r -> r.nodeId().equals(clazz) && r.name().equals("教务"))
            .findFirst()
            .orElseThrow();
    orgs.appointment(org, admin, manager, role.id(), second, true);
    exams.takeover(org, secondAccount, exam, 1, "交接");
    orgs.configureSpace(org, admin, manager, teachers, space, 2);
    time.set(end);
    grades.archive(
        org, secondAccount, exam, exams.read(org, secondAccount, exam).revision(), space);
    assertEquals(rec.resultId(), grades.recordResult(org, admin, rec.id()).id());
    orgs.configureSpace(org, admin, manager, manager, space, 0);
    assertTrue(grades.records(org, admin, "", 10).items().contains(rec));
    error(404, () -> grades.recordResult(org, admin, rec.id()));
  }

  @Test
  void concurrentArchivesReturnOneReceiptAndKeepOnlyOneSetOfReferences() throws Exception {
    var rec = finish();
    time.set(end);
    long revision = examRevision();
    try (var pool = Executors.newFixedThreadPool(2)) {
      Callable<ExamMapper.Archive> action = () -> grades.archive(org, admin, exam, revision, space);
      var results = pool.invokeAll(List.of(action, action));
      assertEquals(results.getFirst().get(), results.getLast().get());
      assertEquals(1, archiveSpaces.duplicate(org, space, rec.resultId(), null));
      assertEquals(1, archiveSpaces.duplicate(org, space, snapshot, null));
    }
  }
}
