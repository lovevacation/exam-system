package com.lazy.examsystem.exam.service;

import static com.lazy.examsystem.common.DomainException.require;
import static com.lazy.examsystem.exam.model.GradingModel.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lazy.examsystem.exam.domain.AutoScorer;
import com.lazy.examsystem.exam.model.AttemptModel;
import com.lazy.examsystem.exam.model.ExamModel;
import com.lazy.examsystem.exam.persistence.AttemptMapper;
import com.lazy.examsystem.exam.persistence.ExamMapper;
import com.lazy.examsystem.exam.persistence.GradingMapper;
import com.lazy.examsystem.paper.model.PaperSnapshotModel;
import com.lazy.examsystem.paper.service.PaperSnapshotStore;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.question.model.QuestionContent;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;

/** 成绩写入由考生行或覆盖整场写入的机构排他锁协调。 */
@Service
public class ResultStore {
  private final GradingMapper db;
  private final ExamMapper exams;
  private final AttemptMapper attempts;
  private final SpaceMapper resources;
  private final PaperSnapshotStore snapshots;
  private final ExamSnapshotReads snapshotReads;
  private final ObjectMapper json;
  private final Clock clock;

  public ResultStore(
      GradingMapper db,
      ExamMapper exams,
      AttemptMapper attempts,
      SpaceMapper resources,
      PaperSnapshotStore snapshots,
      ExamSnapshotReads snapshotReads,
      ObjectMapper json,
      Clock clock) {
    this.db = db;
    this.exams = exams;
    this.attempts = attempts;
    this.resources = resources;
    this.snapshots = snapshots;
    this.snapshotReads = snapshotReads;
    this.json = json;
    this.clock = clock;
  }

  public String encode(Object o) {
    try {
      return json.writeValueAsString(o);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  public List<Item> items(Row r) {
    try {
      return json.readValue(r.itemsJson(), new TypeReference<List<Item>>() {});
    } catch (Exception e) {
      throw new IllegalStateException("成绩项不可解析", e);
    }
  }

  public Map<String, AttemptModel.Answer> answers(AttemptModel.Row a) {
    try {
      return a == null
          ? Map.of()
          : json.readValue(
              a.answersJson(), new TypeReference<Map<String, AttemptModel.Answer>>() {});
    } catch (Exception e) {
      throw new IllegalStateException("作答不可解析", e);
    }
  }

  public record Totals(String state, BigDecimal partial, BigDecimal total) {}

  public Totals totals(List<Item> items, String outcome) {
    BigDecimal partial = BigDecimal.ZERO.setScale(2);
    int pending = 0;
    for (Item i : items) {
      if (i.earnedScore() == null) pending++;
      else partial = partial.add(i.earnedScore());
    }
    String state = pending == 0 ? "FINAL" : pending == items.size() ? "PENDING" : "PARTIAL";
    return new Totals(state, partial, pending == 0 && outcome.equals("NORMAL") ? partial : null);
  }

  public Row requireRow(String org, String id) {
    return requireRow(org, id, "BUSINESS");
  }

  public Row requireRow(String org, String id, String stage) {
    Row r = db.result(org, id);
    var resource = resources.resource(org, id);
    require(
        r != null
            && resource != null
            && resource.available()
            && resource.stage().equals(stage)
            && resource.type().equals("RESULT"),
        404,
        "成绩不存在或不可访问");
    return r;
  }

  /** 一页只补查一次姓名和资源状态。缺失或失效的记录仍拒绝，不静默跳过。 */
  List<View> pageViews(String org, List<Row> rows, String stage) {
    if (rows.isEmpty()) return List.of();
    var names = db.readableNames(org, stage, rows.stream().map(Row::id).toList());
    require(names.size() == rows.size(), 404, "成绩不存在或不可访问");
    return rows.stream().map(r -> view(r, names.get(r.id()))).toList();
  }

  public View view(Row r) {
    return view(r, db.names(r.orgId(), r.id()));
  }

  private View view(Row r, GradingMapper.Names names) {
    return new View(
        r.id(),
        r.examId(),
        r.candidateId(),
        r.ownerMemberId(),
        names.candidateName(),
        names.graderName(),
        r.examTitle(),
        r.outcome(),
        r.gradingState(),
        r.maxScore(),
        r.partialScore(),
        r.totalScore(),
        items(r),
        r.revision(),
        r.assignmentRevision(),
        r.activeTaskId(),
        r.corrected());
  }

  /** 按冻结考生幂等建立成绩，题面可复用缓存，评分标准从独立投影读取。 */
  public void ensure(ExamModel.Row e, ExamModel.Candidate candidate) {
    if (e.state().equals("CANCELLED")) {
      cancelExam(e.orgId(), e.id());
      return;
    }
    if (!e.usesPublishedSettlement()) return;
    var c = exams.candidate(e.orgId(), e.id(), candidate.memberId());
    if (db.byCandidate(e.orgId(), c.id()) != null) return;
    var a = attempts.attempt(e.orgId(), c.id());
    boolean absent = c.participation().equals("ABSENT");
    if (!absent
        && (a == null || !(a.state().equals("SUBMITTED") || a.state().equals("AUTO_SUBMITTED"))))
      return;
    require(e.snapshotId().equals(c.snapshotId()), 404, "成绩关联试卷不可用");
    insert(e, c, a, prepare(e, snapshotReads.body(e), answers(a), absent));
  }

  PreparedScore prepareSubmission(ExamModel.Row exam, AttemptModel.Row attempt) {
    return prepare(exam, snapshotReads.body(exam), answers(attempt), false);
  }

  void saveSubmission(
      ExamModel.Row exam,
      ExamModel.Candidate candidate,
      AttemptModel.Row attempt,
      PreparedScore score) {
    var existing = db.byCandidate(exam.orgId(), candidate.id());
    if (existing == null) {
      insert(exam, candidate, attempt, score);
      return;
    }
    var total = score.totals();
    // The mapper only updates a strictly older automatic result with proven provenance.
    db.replaceAutoScore(exam.orgId(), existing.id(), attempt.id(), attempt.revision(),
        total.state(), total.partial(), total.total(), score.itemsJson(), finalizedAt(total));
  }

  private void insert(
      ExamModel.Row e, ExamModel.Candidate c, AttemptModel.Row a, PreparedScore score) {
    var total = score.totals();
    String id = UUID.randomUUID().toString();
    db.register(e.orgId(), id);
    db.insert(
        new Row(
            id,
            e.orgId(),
            e.id(),
            c.id(),
            c.memberId(),
            a == null ? null : a.id(),
            c.snapshotId(),
            e.title(),
            score.outcome(),
            total.state(),
            score.maxScore(),
            total.partial(),
            total.total(),
            score.itemsJson(),
            0,
            0,
            null,
            false,
            finalizedAt(total),
            null,
            null,
            a == null ? null : a.revision()));
  }

  private LocalDateTime finalizedAt(Totals total) {
    return total.state().equals("FINAL") ? LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC) : null;
  }

  // 后台任务可在写事务外准备成绩材料，入库前仍须复核答卷与任务版本。
  record PreparedScore(String outcome, BigDecimal maxScore, Totals totals, String itemsJson) {}

  private PreparedScore prepare(
      ExamModel.Row e,
      PaperSnapshotModel.View view,
      Map<String, AttemptModel.Answer> answers,
      boolean absent) {
    var standards = snapshots.answerKey(e.orgId(), e.snapshotId());
    var positions =
        view.body().items().stream()
            .map(com.lazy.examsystem.paper.model.PaperSnapshotModel.Item::position)
            .collect(java.util.stream.Collectors.toSet());
    require(positions.containsAll(answers.keySet()), 409, "作答包含不属于快照的题位");
    List<Item> items = new ArrayList<>();
    for (var item : view.body().items()) {
      require(standards.containsKey(item.position()), 404, "快照内容不可用");
      items.addAll(
          AutoScorer.score(
              item,
              QuestionContent.combine(item.content(), standards.get(item.position())),
              answers.get(item.position()),
              absent));
    }
    require(!items.isEmpty(), 409, "成绩没有计分项");
    String outcome = absent ? "ABSENT" : "NORMAL";
    return new PreparedScore(outcome, view.maxScore(), totals(items, outcome), encode(items));
  }

  public boolean detailsOpen(ExamModel.Row e, String candidate) {
    var p = db.policy(e.orgId(), e.id());
    var r = db.byCandidate(e.orgId(), candidate);
    var source = resources.resource(e.orgId(), e.snapshotId());
    var resultResource = r == null ? null : resources.resource(e.orgId(), r.id());
    return source != null
        && source.available()
        && source.stage().equals("BUSINESS")
        && resultResource != null
        && resultResource.available()
        && resultResource.stage().equals("BUSINESS")
        && r != null
        && r.gradingState().equals("FINAL")
        && e.state().equals("PUBLISHED")
        && p != null
        && p.mode().equals("DETAILS")
        && !LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).isBefore(e.endAt());
  }

  public void cancelExam(String org, String exam) {
    db.cancelResults(org, exam);
    db.cancelTasks(org, exam);
  }

  void cancelCandidate(String org, String candidate) {
    var result = db.byCandidate(org, candidate);
    if (result == null || result.outcome().equals("CANCELLED")) return;
    if (result.activeTaskId() != null)
      db.taskState(org, result.activeTaskId(), "CANCELLED", null, null);
    db.cancelResult(org, result.id());
  }
}
