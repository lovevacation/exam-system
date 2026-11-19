package com.lazy.examsystem.exam.service;

import static com.lazy.examsystem.common.DomainException.require;
import static com.lazy.examsystem.exam.AttemptModel.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.*;
import com.lazy.examsystem.common.DomainException;
import com.lazy.examsystem.exam.*;
import com.lazy.examsystem.exam.persistence.AttemptMapper;
import com.lazy.examsystem.exam.persistence.ExamMapper;
import com.lazy.examsystem.paper.*;
import com.lazy.examsystem.paper.service.PaperSnapshotStore;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.question.QuestionRows.Attachment;
import com.lazy.examsystem.question.service.QuestionService;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class AttemptService {
  private final com.lazy.examsystem.identity.OrganizationAccess organization;
  private final OrgMapper orgs;
  private final ExamMapper exams;
  private final AttemptMapper db;
  private final SpaceMapper resources;
  private final PaperSnapshotStore snapshots;
  private final ExamSnapshotReads snapshotReads;
  private final ObjectMapper json;
  private final Clock clock;
  private final ResultStore results;

  @Value("${exam.attempts.max-answer-bytes:1048576}")
  private int maxBytes;

  public AttemptService(
      com.lazy.examsystem.identity.OrganizationAccess organization,
      OrgMapper orgs,
      ExamMapper exams,
      AttemptMapper db,
      SpaceMapper resources,
      PaperSnapshotStore snapshots,
      ExamSnapshotReads snapshotReads,
      ObjectMapper json,
      Clock clock,
      ResultStore results) {
    this.organization = organization;
    this.orgs = orgs;
    this.results = results;
    this.exams = exams;
    this.db = db;
    this.resources = resources;
    this.snapshots = snapshots;
    this.snapshotReads = snapshotReads;
    this.clock = clock;
    this.json = json.copy().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
  }

  private String id() {
    return UUID.randomUUID().toString();
  }

  private LocalDateTime now() {
    return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
  }

  private void lock(String org) {
    require(orgs.lock(org) != null, 404, "机构不存在");
  }

  private String encode(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private String bounded(Map<String, Answer> answers) {
    String s = encode(answers);
    require(s.getBytes(StandardCharsets.UTF_8).length <= maxBytes, 413, "作答总量超过容量限制");
    return s;
  }

  private Map<String, Answer> answers(Row row) {
    try {
      return new TreeMap<>(
          json.readValue(row.answersJson(), new TypeReference<Map<String, Answer>>() {}));
    } catch (Exception e) {
      throw new IllegalStateException("作答数据不可解析", e);
    }
  }

  private record Gate(ExamModel.Row exam, ExamModel.Candidate candidate) {}

  /** 以发布时冻结的考生和快照关系限定本人作答入口。 */
  private Gate own(String org, String actor, String exam) {
    var member = organization.member(org, actor);
    var e = exams.exam(org, exam);
    require(exams.archive(org, exam) == null, 409, "考试已归档，请使用个人成绩入口");
    var c = exams.candidate(org, exam, member.id());
    require(
        e != null && c != null && (e.state().equals("PUBLISHED") || e.state().equals("CANCELLED")),
        404,
        "没有本人的考试记录");
    require(
        e.snapshotId().equals(c.snapshotId()) && exams.bound(org, exam, c.snapshotId()) == 1,
        404,
        "本场试卷关联不可用");
    return new Gate(e, c);
  }

  /** 在业务入口和后台任务中复用截止结算逻辑，按已保存答案自动收卷。 */
  private Row settle(ExamModel.Row e, ExamModel.Candidate c, LocalDateTime t) {
    Row a = db.attempt(e.orgId(), c.id());
    if (e.state().equals("CANCELLED")) {
      db.cancel(e.orgId(), e.id());
      results.cancelExam(e.orgId(), e.id());
      return db.attempt(e.orgId(), c.id());
    }
    if (!e.state().equals("PUBLISHED")) return a;
    if (a == null) {
      if (!t.isBefore(e.endAt()) && c.participation().equals("NOT_STARTED"))
        db.participation(e.orgId(), c.id(), "ABSENT");
    } else if (a.state().equals("IN_PROGRESS") && !t.isBefore(a.deadlineAt())) {
      require(
          db.seal(
                  e.orgId(),
                  a.id(),
                  a.revision(),
                  a.answersJson(),
                  "AUTO_SUBMITTED",
                  a.deadlineAt(),
                  null)
              == 1,
          409,
          "答卷状态已变化");
      db.participation(e.orgId(), c.id(), "SUBMITTED");
    }
    results.ensure(e, c);
    return db.attempt(e.orgId(), c.id());
  }

  private View view(Row row) {
    if (row == null) return null;
    var r = resources.resource(row.orgId(), row.id());
    require(
        r != null && r.available() && r.stage().equals("BUSINESS") && r.type().equals("ATTEMPT"),
        404,
        "答卷不可访问");
    var e = exams.exam(row.orgId(), row.examId());
    boolean visible = now().isBefore(e.endAt()) || results.detailsOpen(e, row.candidateId());
    return new View(
        row.id(),
        row.snapshotId(),
        row.startedAt(),
        row.deadlineAt(),
        row.submittedAt(),
        row.state(),
        row.revision(),
        visible ? answers(row) : Map.of(),
        visible);
  }

  private Session session(Gate gate, Row row) {
    var c = exams.candidate(gate.exam().orgId(), gate.exam().id(), gate.candidate().memberId());
    return new Session(
        gate.exam().id(), c.id(), gate.exam().state(), c.participation(), now(), view(row));
  }

  public Session start(String org, String actor, String exam) {
    lock(org);
    Gate gate = own(org, actor, exam);
    LocalDateTime t = now();
    Row a = settle(gate.exam(), gate.candidate(), t);
    if (a != null || gate.exam().state().equals("CANCELLED") || !t.isBefore(gate.exam().endAt()))
      return session(gate, a);
    require(!t.isBefore(gate.exam().startAt()), 409, "考试尚未开始");
    snapshotReads.body(gate.exam());
    // Snapshot validation/IO must not let a start cross the fixed end time.
    t = now();
    if (!t.isBefore(gate.exam().endAt())) {
      settle(gate.exam(), gate.candidate(), t);
      return session(gate, null);
    }
    LocalDateTime started = t.withNano(0),
        deadline = started.plusMinutes(gate.exam().durationMinutes());
    if (deadline.isAfter(gate.exam().endAt())) deadline = gate.exam().endAt();
    String aid = id();
    db.register(org, aid);
    a =
        new Row(
            aid,
            org,
            exam,
            gate.candidate().id(),
            gate.candidate().snapshotId(),
            started,
            deadline,
            null,
            "IN_PROGRESS",
            "{}",
            0,
            null,
            null,
            null);
    db.insert(a);
    db.participation(org, gate.candidate().id(), "IN_PROGRESS");
    orgs.audit(
        id(), org, actor, "START_EXAM_ATTEMPT", aid, "exam=" + exam + "; deadline=" + deadline);
    return session(gate, db.attempt(org, gate.candidate().id()));
  }

  public Session current(String org, String actor, String exam) {
    lock(org);
    Gate gate = own(org, actor, exam);
    return session(gate, settle(gate.exam(), gate.candidate(), now()));
  }

  public static final class ClosedAttempt extends DomainException {
    public ClosedAttempt() {
      super(409, "当前不开放作答或考生试卷读取");
    }
  }

  private Row active(Gate gate) {
    Row a = settle(gate.exam(), gate.candidate(), now());
    if (a == null
        && (!now().isBefore(gate.exam().endAt()) || gate.exam().state().equals("CANCELLED")))
      throw new ClosedAttempt();
    require(a != null, 409, "请先开始考试");
    return a;
  }

  private Outcome outcome(boolean accepted, String code, Row a) {
    return new Outcome(accepted, code, now(), view(a));
  }

  private Outcome unavailable(Gate g, Row a) {
    if (g.exam().state().equals("CANCELLED") || a.state().equals("CANCELLED"))
      return outcome(false, "EXAM_CANCELLED", a);
    if (a.state().equals("AUTO_SUBMITTED")) return outcome(false, "DEADLINE_PASSED", a);
    return null;
  }

  private Map<String, Answer> merge(Gate gate, Row row, Map<String, Answer> patch) {
    require(patch != null && patch.size() <= 200, 400, "作答批次缺失或题项过多");
    bounded(patch);
    var body = snapshotReads.body(gate.exam()).body();
    Map<String, PaperSnapshotModel.Item> items = new HashMap<>();
    body.items().forEach(i -> items.put(i.position(), i));
    var result = answers(row);
    for (var entry : patch.entrySet()) {
      var q = items.get(entry.getKey());
      require(q != null, 400, "作答题位不属于本场试卷");
      AnswerValidator.validate(q.content(), entry.getValue());
      if (entry.getValue() == null) result.remove(entry.getKey());
      else result.put(entry.getKey(), entry.getValue());
    }
    bounded(result);
    return result;
  }

  @Transactional(noRollbackFor = ClosedAttempt.class)
  public Outcome save(
      String org, String actor, String exam, long revision, Map<String, Answer> patch) {
    lock(org);
    Gate gate = own(org, actor, exam);
    Row a = active(gate);
    Outcome unavailable = unavailable(gate, a);
    if (unavailable != null) return unavailable;
    require(a.state().equals("IN_PROGRESS") && a.revision() == revision, 409, "答卷状态或修订已变化");
    var merged = merge(gate, a, patch);
    String prepared = bounded(merged);
    // 合并与校验耗时计入作答窗口。提交写入前再次确认截止状态。
    LocalDateTime decisionTime = now();
    a = settle(gate.exam(), gate.candidate(), decisionTime);
    if (!a.state().equals("IN_PROGRESS")) return outcome(false, "DEADLINE_PASSED", a);
    require(db.save(org, a.id(), revision, prepared) == 1, 409, "答卷已变化");
    return outcome(true, "SAVED", db.attempt(org, gate.candidate().id()));
  }

  @Transactional(noRollbackFor = ClosedAttempt.class)
  public Outcome submit(
      String org, String actor, String exam, long revision, Map<String, Answer> patch) {
    lock(org);
    Gate gate = own(org, actor, exam);
    Row a = active(gate);
    Outcome unavailable = unavailable(gate, a);
    if (unavailable != null) return unavailable;
    require(patch != null && patch.size() <= 200, 400, "最终作答批次必填");
    String hash = QuestionService.hash(bounded(patch).getBytes(StandardCharsets.UTF_8));
    if (a.state().equals("SUBMITTED")) {
      require(
          Objects.equals(a.submittedFromRevision(), revision) && hash.equals(a.submissionHash()),
          409,
          "与已提交的答卷请求不同");
      return outcome(true, "SUBMITTED", a);
    }
    require(a.state().equals("IN_PROGRESS") && a.revision() == revision, 409, "答卷状态或修订已变化");
    var merged = merge(gate, a, patch);
    String prepared = bounded(merged);
    LocalDateTime decisionTime = now();
    a = settle(gate.exam(), gate.candidate(), decisionTime);
    if (!a.state().equals("IN_PROGRESS")) return outcome(false, "DEADLINE_PASSED", a);
    require(
        db.seal(org, a.id(), revision, prepared, "SUBMITTED", decisionTime.withNano(0), hash) == 1,
        409,
        "答卷已变化");
    db.participation(org, gate.candidate().id(), "SUBMITTED");
    results.ensure(gate.exam(), gate.candidate());
    orgs.audit(
        id(), org, actor, "SUBMIT_EXAM_ATTEMPT", a.id(), "exam=" + exam + "; revision=" + revision);
    return outcome(true, "SUBMITTED", db.attempt(org, gate.candidate().id()));
  }

  private Row reading(Gate gate) {
    Row a = active(gate);
    if (!gate.exam().state().equals("PUBLISHED") || !a.state().equals("IN_PROGRESS"))
      throw new ClosedAttempt();
    view(a);
    return a;
  }

  @Transactional(noRollbackFor = ClosedAttempt.class)
  public Paper paper(String org, String actor, String exam) {
    lock(org);
    Gate gate = own(org, actor, exam);
    reading(gate);
    var row = snapshotReads.body(gate.exam());
    var body = row.body();
    var sections =
        body.structure().sections().stream()
            .map(
                s ->
                    new Section(
                        s.id(),
                        s.title(),
                        s.groups().stream()
                            .map(g -> new Group(g.id(), g.type(), g.count(), g.maxScore()))
                            .toList()))
            .toList();
    var items =
        body.items().stream()
            .map(i -> new Item(i.position(), i.source().gradingPoints(), i.content()))
            .toList();
    return new Paper(row.id(), row.title(), row.maxScore(), sections, items);
  }

  @Transactional(noRollbackFor = ClosedAttempt.class)
  public Attachment file(String org, String actor, String exam, String position, String file) {
    lock(org);
    Gate gate = own(org, actor, exam);
    reading(gate);
    return snapshots.bodyFile(org, snapshotReads.body(gate.exam()), position, file);
  }

  /**
   * Internal deadline reconciliation. Account validity never prevents sealing an already-started
   * attempt.
   */
  public void reconcileMember(String org, String exam, String member) {
    lock(org);
    var e = exams.exam(org, exam);
    var c = exams.candidate(org, exam, member);
    if (e != null && c != null) settle(e, c, now());
  }

  public void reconcileExam(String org, String exam) {
    lock(org);
    var e = exams.exam(org, exam);
    if (e == null) return;
    LocalDateTime t = now();
    for (var c : db.candidates(org, exam)) settle(e, c, t);
  }

  public void cancelExam(String org, String exam) {
    lock(org);
    var e = exams.exam(org, exam);
    require(e != null && e.state().equals("CANCELLED"), 409, "考试未取消");
    db.cancel(org, exam);
    results.cancelExam(org, exam);
  }
}
