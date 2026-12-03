package com.lazy.examsystem.exam.service;

import static com.lazy.examsystem.common.DomainException.require;
import static com.lazy.examsystem.exam.model.AttemptModel.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.*;
import com.lazy.examsystem.common.DomainException;
import com.lazy.examsystem.exam.domain.AnswerValidator;
import com.lazy.examsystem.exam.model.ExamModel;
import com.lazy.examsystem.exam.persistence.AttemptMapper;
import com.lazy.examsystem.exam.persistence.ExamMapper;
import com.lazy.examsystem.exam.persistence.SubmissionJobMapper;
import com.lazy.examsystem.exam.persistence.SubmissionJobMapper.Job;
import com.lazy.examsystem.paper.model.PaperSnapshotModel;
import com.lazy.examsystem.paper.service.PaperSnapshotStore;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.question.persistence.QuestionRows.Attachment;
import com.lazy.examsystem.question.service.QuestionService;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 校验考生作答窗口并协调保存、封卷与评分。 */
@Service
public class AttemptService {
  private final com.lazy.examsystem.identity.service.OrganizationAccess organization;
  private final OrgMapper orgs;
  private final ExamMapper exams;
  private final AttemptMapper db;
  private final SpaceMapper resources;
  private final PaperSnapshotStore snapshots;
  private final ExamSnapshotReads snapshotReads;
  private final ObjectMapper json;
  private final Clock clock;
  private final ResultStore results;
  private final SubmissionJobMapper queue;
  private final TransactionTemplate transactions;
  private final long finalSaveLeadMillis;
  private final long finalSaveJitterMillis;

  @Value("${exam.attempts.max-answer-bytes:1048576}")
  private int maxBytes;

  public AttemptService(
      com.lazy.examsystem.identity.service.OrganizationAccess organization,
      OrgMapper orgs,
      ExamMapper exams,
      AttemptMapper db,
      SpaceMapper resources,
      PaperSnapshotStore snapshots,
      ExamSnapshotReads snapshotReads,
      ObjectMapper json,
      Clock clock,
      ResultStore results,
      SubmissionJobMapper queue,
      PlatformTransactionManager transactionManager,
      @Value("${exam.attempts.final-save-lead-seconds:20}") int finalSaveLeadSeconds,
      @Value("${exam.attempts.final-save-jitter-seconds:40}") int finalSaveJitterSeconds) {
    if (finalSaveLeadSeconds <= 0 || finalSaveJitterSeconds < 0)
      throw new IllegalArgumentException(
          "The final save lead must be positive and jitter nonnegative");
    this.organization = organization;
    this.orgs = orgs;
    this.results = results;
    this.queue = queue;
    this.finalSaveLeadMillis = finalSaveLeadSeconds * 1000L;
    this.finalSaveJitterMillis = finalSaveJitterSeconds * 1000L;
    this.exams = exams;
    this.db = db;
    this.resources = resources;
    this.snapshots = snapshots;
    this.snapshotReads = snapshotReads;
    this.clock = clock;
    this.transactions = new TransactionTemplate(transactionManager);
    this.transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    this.json = json.copy().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
  }

  private String id() {
    return UUID.randomUUID().toString();
  }

  private LocalDateTime now() {
    return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
  }

  private ExamModel.Row shareExam(String org, String exam) {
    // 资源与审计写入的外键也使用机构共享锁。先取得它，再锁场次和考生。
    require(orgs.share(org) != null, 404, "机构不存在");
    return exams.share(org, exam);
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
  private Gate own(String org, String actor, String exam, boolean lockCandidate) {
    var e = lockCandidate ? shareExam(org, exam) : exams.exam(org, exam);
    var member = organization.member(org, actor);
    require(exams.archive(org, exam) == null, 409, "考试已归档，请使用个人成绩入口");
    var c =
        lockCandidate
            ? exams.lockCandidate(org, exam, member.id())
            : exams.candidate(org, exam, member.id());
    require(e != null && c != null && e.hasCandidateEntries(), 404, "没有本人的考试记录");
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
      if (a != null && a.state().equals("IN_PROGRESS")) db.cancelAttempt(e.orgId(), a.id());
      results.cancelCandidate(e.orgId(), c.id());
      return db.attempt(e.orgId(), c.id());
    }
    if (!e.usesPublishedSettlement()) return a;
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
    if (a == null || !a.state().equals("SUBMITTED") || queue.pending(e.orgId(), a.id()) == 0)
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
        gate.exam().id(),
        c.id(),
        gate.exam().state(),
        c.participation(),
        now(),
        view(row),
        finalSaveAt(row));
  }

  private LocalDateTime finalSaveAt(Row row) {
    if (row == null || !row.state().equals("IN_PROGRESS")) return null;
    long duration = Duration.between(row.startedAt(), row.deadlineAt()).toMillis();
    long lead = Math.min(finalSaveLeadMillis, duration / 2);
    long spread = Math.min(finalSaveJitterMillis, duration - lead);
    long offset = Math.floorMod(Objects.hash(row.examId(), row.candidateId()), spread + 1);
    return row.deadlineAt().minusNanos((lead + offset) * 1_000_000L);
  }

  public Session start(String org, String actor, String exam) {
    Gate gate = own(org, actor, exam, false);
    var e = gate.exam();
    String snapshot = null;
    if (e.state().equals("PUBLISHED") && db.attempt(org, gate.candidate().id()) == null) {
      LocalDateTime t = now();
      require(!t.isBefore(e.startAt()), 409, "考试尚未开始");
      if (t.isBefore(e.endAt())) snapshot = snapshotReads.body(e).id();
    }
    String preparedSnapshot = snapshot;
    return transactions.execute(status -> startLocked(org, actor, exam, preparedSnapshot));
  }

  private Session startLocked(String org, String actor, String exam, String snapshot) {
    Gate gate = own(org, actor, exam, true);
    LocalDateTime t = now();
    Row a = settle(gate.exam(), gate.candidate(), t);
    if (a != null || !gate.exam().state().equals("PUBLISHED") || !t.isBefore(gate.exam().endAt()))
      return session(gate, a);
    require(!t.isBefore(gate.exam().startAt()), 409, "考试尚未开始");
    require(gate.exam().snapshotId().equals(snapshot), 409, "考试试卷已变化");
    snapshotReads.requireAvailable(gate.exam());
    // 卷面预读和等待锁的时间都计入考试窗口。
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

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public Session current(String org, String actor, String exam) {
    Gate gate = own(org, actor, exam, true);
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
    if (g.exam().state().equals("INVALIDATED")) return outcome(false, "EXAM_INVALIDATED", a);
    if (g.exam().state().equals("CANCELLED") || a.state().equals("CANCELLED"))
      return outcome(false, "EXAM_CANCELLED", a);
    if (a.state().equals("AUTO_SUBMITTED")) return outcome(false, "DEADLINE_PASSED", a);
    return null;
  }

  private Map<String, Answer> merge(
      PaperSnapshotModel.Body body, Row row, Map<String, Answer> patch) {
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
    return result;
  }

  public Outcome save(
      String org, String actor, String exam, long revision, Map<String, Answer> patch) {
    return write(org, actor, exam, revision, patch, false);
  }

  public Outcome submit(
      String org, String actor, String exam, long revision, Map<String, Answer> patch) {
    return write(org, actor, exam, revision, patch, true);
  }

  private record PreparedWrite(String attemptId, String answers, String hash) {}

  /** 先准备冻结卷面和答案，写入时用答卷 ID 与版本确认预读的数据仍然有效。 */
  private PreparedWrite prepareWrite(
      Gate gate, long revision, Map<String, Answer> patch, boolean submit) {
    Row a = db.attempt(gate.exam().orgId(), gate.candidate().id());
    if (a == null) return null;
    boolean update =
        gate.exam().state().equals("PUBLISHED")
            && a.state().equals("IN_PROGRESS")
            && a.revision() == revision
            && now().isBefore(a.deadlineAt());
    if (!update && !(submit && a.state().equals("SUBMITTED"))) return null;
    require(patch != null && patch.size() <= 200, 400, submit ? "最终作答批次必填" : "作答批次缺失或题项过多");
    String request = bounded(patch);
    String hash = submit ? QuestionService.hash(request.getBytes(StandardCharsets.UTF_8)) : null;
    if (!update) return new PreparedWrite(a.id(), null, hash);
    if (submit && patch.isEmpty()) return new PreparedWrite(a.id(), a.answersJson(), hash);
    var paper = snapshotReads.body(gate.exam());
    var merged = merge(paper.body(), a, patch);
    return new PreparedWrite(a.id(), bounded(merged), hash);
  }

  private Outcome write(
      String org,
      String actor,
      String exam,
      long revision,
      Map<String, Answer> patch,
      boolean submit) {
    var prepared = prepareWrite(own(org, actor, exam, false), revision, patch, submit);
    var result =
        transactions.execute(status -> writeLocked(org, actor, exam, revision, prepared, submit));
    // 无答卷的迟到请求也要提交缺考结算，再向调用方返回 409。
    if (result == null) throw new ClosedAttempt();
    return result;
  }

  private Outcome writeLocked(
      String org,
      String actor,
      String exam,
      long revision,
      PreparedWrite prepared,
      boolean submit) {
    Gate gate = own(org, actor, exam, true);
    Row a;
    try {
      a = active(gate);
    } catch (ClosedAttempt closed) {
      return null;
    }
    if (submit && a.state().equals("SUBMITTED")) {
      require(
          prepared != null
              && Objects.equals(a.submittedFromRevision(), revision)
              && Objects.equals(prepared.hash(), a.submissionHash()),
          409,
          "与已提交的答卷请求不同");
      return outcome(true, "SUBMITTED", a);
    }
    Outcome unavailable = unavailable(gate, a);
    if (unavailable != null) return unavailable;
    require(a.state().equals("IN_PROGRESS") && a.revision() == revision, 409, "答卷状态或修订已变化");
    require(
        prepared != null && a.id().equals(prepared.attemptId()) && prepared.answers() != null,
        409,
        "答卷已变化");
    if (!submit) snapshotReads.requireAvailable(gate.exam());
    LocalDateTime decisionTime = now();
    if (!decisionTime.isBefore(a.deadlineAt()))
      return outcome(false, "DEADLINE_PASSED", settle(gate.exam(), gate.candidate(), decisionTime));
    if (!submit) {
      require(db.save(org, a.id(), revision, prepared.answers()) == 1, 409, "答卷已变化");
      return outcome(true, "SAVED", db.attempt(org, gate.candidate().id()));
    }
    require(
        db.seal(
                org,
                a.id(),
                revision,
                prepared.answers(),
                "SUBMITTED",
                decisionTime.withNano(0),
                prepared.hash())
            == 1,
        409,
        "答卷已变化");
    db.participation(org, gate.candidate().id(), "SUBMITTED");
    // 只有封卷和待评分消息一起持久化成功，调用方才收到交卷成功。
    queue.enqueue(org, a.id(), a.revision() + 1, decisionTime.withNano(0));
    orgs.audit(
        id(), org, actor, "SUBMIT_EXAM_ATTEMPT", a.id(), "exam=" + exam + "; revision=" + revision);
    return outcome(true, "SUBMITTED", db.attempt(org, gate.candidate().id()));
  }

  public boolean finishSubmission(Job job) {
    if (queue.active(job) == null) return false;
    var exam = exams.exam(job.orgId(), job.examId());
    var candidate = exams.candidate(job.orgId(), job.examId(), job.memberId());
    var attempt = submittedAttempt(job, exam, candidate);
    // 题面解码、评分和成绩项序列化不持有写事务的场次及考生锁。
    var score = results.prepareSubmission(exam, attempt);
    return Boolean.TRUE.equals(transactions.execute(status -> storeSubmission(job, score)));
  }

  /** 在短事务中复核封卷和任务版本，原子写入成绩并确认队列任务。 */
  private boolean storeSubmission(Job job, ResultStore.PreparedScore score) {
    var exam = shareExam(job.orgId(), job.examId());
    var candidate = exams.lockCandidate(job.orgId(), job.examId(), job.memberId());
    if (queue.lockActive(job) == null) return false;
    var attempt = submittedAttempt(job, exam, candidate);
    snapshotReads.requireAvailable(exam);
    results.saveSubmission(exam, candidate, attempt, score);
    return queue.complete(job) == 1;
  }

  private Row submittedAttempt(Job job, ExamModel.Row exam, ExamModel.Candidate candidate) {
    var attempt = candidate == null ? null : db.attempt(job.orgId(), candidate.id());
    require(
        exam != null
            && exam.usesPublishedSettlement()
            && attempt != null
            && attempt.id().equals(job.attemptId())
            && attempt.state().equals("SUBMITTED")
            && attempt.revision() == job.attemptRevision()
            && exam.snapshotId().equals(candidate.snapshotId())
            && exam.snapshotId().equals(attempt.snapshotId()),
        409,
        "交卷任务关联不可用");
    return attempt;
  }

  private Row reading(Gate gate) {
    Row a = active(gate);
    if (!gate.exam().state().equals("PUBLISHED") || !a.state().equals("IN_PROGRESS"))
      throw new ClosedAttempt();
    view(a);
    return a;
  }

  @Transactional(isolation = Isolation.READ_COMMITTED, noRollbackFor = ClosedAttempt.class)
  public Paper paper(String org, String actor, String exam) {
    Gate gate = own(org, actor, exam, true);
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

  @Transactional(isolation = Isolation.READ_COMMITTED, noRollbackFor = ClosedAttempt.class)
  public Attachment file(String org, String actor, String exam, String position, String file) {
    Gate gate = own(org, actor, exam, true);
    reading(gate);
    return snapshots.bodyFile(org, snapshotReads.body(gate.exam()), position, file);
  }

  /**
   * Internal deadline reconciliation. Account validity never prevents sealing an already-started
   * attempt.
   */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void reconcileMember(String org, String exam, String member) {
    var e = shareExam(org, exam);
    var c = exams.lockCandidate(org, exam, member);
    if (e != null && c != null) settle(e, c, now());
  }

  @Transactional
  public void reconcileExam(String org, String exam) {
    require(orgs.lock(org) != null, 404, "机构不存在");
    var e = exams.exam(org, exam);
    if (e == null) return;
    LocalDateTime t = now();
    for (var c : db.candidates(org, exam)) settle(e, c, t);
  }

  // 调用者持有机构共享锁和场次排他锁。
  void cancelExam(String org, String exam) {
    db.cancel(org, exam);
    results.cancelExam(org, exam);
  }
}
