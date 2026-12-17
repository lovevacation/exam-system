package com.lazy.examsystem.exam.service;

import static com.lazy.examsystem.common.DomainException.require;
import static com.lazy.examsystem.exam.model.GradingModel.*;

import com.fasterxml.jackson.databind.*;
import com.lazy.examsystem.common.*;
import com.lazy.examsystem.common.logging.RequestTrace;
import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.common.permission.PeopleSelector;
import com.lazy.examsystem.common.permission.PeopleSelector.*;
import com.lazy.examsystem.common.permission.PermissionGraph;
import com.lazy.examsystem.exam.model.AttemptModel;
import com.lazy.examsystem.exam.model.ExamModel;
import com.lazy.examsystem.exam.model.ExamModel.Page;
import com.lazy.examsystem.exam.model.GradingModel.Record;
import com.lazy.examsystem.exam.model.WrongQuestion;
import com.lazy.examsystem.exam.persistence.AttemptMapper;
import com.lazy.examsystem.exam.persistence.ExamMapper;
import com.lazy.examsystem.exam.persistence.GradingMapper;
import com.lazy.examsystem.exam.persistence.SubmissionJobMapper;
import com.lazy.examsystem.exam.persistence.SubmissionJobMapper.FailedJob;
import com.lazy.examsystem.identity.service.OrganizationAccess;
import com.lazy.examsystem.paper.domain.PaperRules;
import com.lazy.examsystem.paper.service.PaperSnapshotStore;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.Rows.*;
import com.lazy.examsystem.question.model.QuestionContent;
import com.lazy.examsystem.question.persistence.QuestionRows.Attachment;
import com.lazy.examsystem.question.service.QuestionService;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 协调阅卷分派、评分修订、成绩发布及归档。 */
@Service
@Transactional
public class GradingService {
  private final OrganizationAccess organization;
  private final OrgMapper orgs;
  private final ExamMapper exams;
  private final GradingMapper db;
  private final AttemptMapper attempts;
  private final AttemptService lifecycle;
  private final ResultStore store;
  private final PaperSnapshotStore snapshots;
  private final SpaceMapper resources;
  private final ObjectMapper json;
  private final Clock clock;
  private final com.lazy.examsystem.space.service.SpaceAccess spaces;
  private final SubmissionJobMapper submissionJobs;

  public GradingService(
      OrganizationAccess organization,
      OrgMapper orgs,
      ExamMapper exams,
      GradingMapper db,
      AttemptMapper attempts,
      AttemptService lifecycle,
      ResultStore store,
      PaperSnapshotStore snapshots,
      SpaceMapper resources,
      ObjectMapper json,
      Clock clock,
      com.lazy.examsystem.space.service.SpaceAccess spaces,
      SubmissionJobMapper submissionJobs) {
    this.organization = organization;
    this.spaces = spaces;
    this.orgs = orgs;
    this.exams = exams;
    this.db = db;
    this.attempts = attempts;
    this.lifecycle = lifecycle;
    this.store = store;
    this.snapshots = snapshots;
    this.resources = resources;
    this.json = json.copy().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
    this.clock = clock;
    this.submissionJobs = submissionJobs;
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

  private Member member(String org, String actor) {
    return organization.member(org, actor);
  }

  private PermissionGraph graph(String org) {
    return organization.graph(org);
  }

  private ExamModel.Row exam(String org, String id) {
    var e = exams.exam(org, id);
    require(e != null && !e.state().equals("DISCARDED"), 404, "考试不存在或不可访问");
    return e;
  }

  private boolean owner(Member m, ExamModel.Row e) {
    return e.ownerMemberId().equals(m.id())
        && graph(e.orgId()).allowsOperation(m.id(), e.contextId(), Capability.EXAM_ORGANIZE);
  }

  private ExamModel.Row owned(String org, String actor, String id) {
    var m = member(org, actor);
    var e = exam(org, id);
    require(owner(m, e), 404, "没有本场组织资格与负责关系");
    return e;
  }

  @Transactional(readOnly = true)
  public Page<FailedJob> failedSubmissionJobs(
      String org, String actor, String exam, String after, int limit) {
    page(after, limit);
    owned(org, actor, exam);
    var rows = submissionJobs.failed(org, exam, after, limit);
    return new Page<>(rows, rows.size() == limit ? rows.getLast().attemptId() : null);
  }

  /** 仅当前负责人可恢复已暂停的任务。恢复修订用于区分重放与新执行。 */
  public void recoverSubmissionJob(
      String org, String actor, String exam, String attempt, long revision) {
    lock(org);
    owned(org, actor, exam);
    require(submissionJobs.recover(org, exam, attempt, revision, now(), RequestTrace.current()) == 1,
        409, "待恢复评分任务已变化");
    orgs.audit(id(), org, actor, "RECOVER_EXAM_SCORING", attempt,
        "exam=" + exam + "; recoveryRevision=" + revision);
  }

  /** 在同一机构事务内交接成绩和答卷，保留原记录 ID 及其阅卷关联。 */
  public ExamMapper.Archive archive(
      String org, String actor, String exam, long revision, String space) {
    lock(org);
    var e = owned(org, actor, exam);
    var destination = spaces.requireLevel(org, actor, space, 2, false);
    require(!destination.publicRead(), 409, "正式考试归档需要私有空间");
    require(e.revision() == revision, 409, "考试修订已变化");
    var existing = exams.archive(org, exam);
    if (existing != null) {
      require(existing.spaceId().equals(space), 409, "本场已归档到其他空间");
      return existing;
    }
    require(e.state().equals("PUBLISHED") && !now().isBefore(e.endAt()), 409, "考试尚不可归档");
    lifecycle.reconcileExam(org, exam);
    var archive = new ExamMapper.Archive(id(), org, exam, space, revision);
    exams.insertArchive(archive);
    exams.addRosterRef(archive.id());
    for (var candidate : attempts.candidates(org, exam)) {
      var r = db.byCandidate(org, candidate.id());
      require(
          r != null && r.gradingState().equals("FINAL") && r.activeTaskId() == null,
          409,
          "阅卷或纠错尚未完成");
      require(r.attemptId() == null || submissionJobs.pending(org, r.attemptId()) == 0,
          409, "自动评分尚未完成");
      handoff(org, space, r.id());
      if (r.attemptId() != null) handoff(org, space, r.attemptId());
    }
    String snapshot = e.snapshotId();
    snapshots.validate(snapshots.get(org, exams.snapshotPaper(org, snapshot), snapshot));
    if (resources.resourceRef(org, space, snapshot) == null) addRef(org, space, snapshot);
    // 共享快照仍被其他运行期考试持有时，等最后一场交接再切换阶段。
    if (exams.remainingBindings(org, snapshot) == 0)
      require(resources.handoff(org, snapshot) == 1, 409, "快照交接失败");
    orgs.audit(id(), org, actor, "ARCHIVE_EXAM", exam, "space=" + space);
    return archive;
  }

  private void addRef(String org, String space, String resource) {
    resources.insertRef(new SpaceRows.Ref(id(), org, space, null, resource));
  }

  private void handoff(String org, String space, String resource) {
    require(resources.handoff(org, resource) == 1, 409, "资源不可归档");
    addRef(org, space, resource);
  }

  private void archivedRead(ExamMapper.Archive archive, String actor, String resource) {
    String org = archive.orgId(), space = archive.spaceId();
    String ref = resources.resourceRef(org, space, resource);
    spaces.requireReference(org, actor, space, ref, 1);
  }

  public Page<ArchivedRoster> archivedRosters(
      String org, String actor, String space, String after, int limit) {
    page(after, limit);
    spaces.requireLevel(org, actor, space, 1, false);
    var rows = exams.rosters(org, space, after, limit);
    return new Page<>(rows, rows.size() == limit ? rows.getLast().id() : null);
  }

  public void removeRosterReference(String org, String actor, String space, String id) {
    lock(org);
    spaces.requireLevel(org, actor, space, 2, false);
    var archive = exams.archiveById(org, id);
    require(archive != null && archive.spaceId().equals(space), 404, "归档名单不可访问");
    require(exams.removeRosterRef(id) == 1, 409, "名单引用已变化");
    orgs.audit(id(), org, actor, "REMOVE_ROSTER_REFERENCE", id, "space=" + space);
  }

  public Page<ExamModel.Candidate> archivedRoster(
      String org, String actor, String space, String archiveId, String after, int limit) {
    page(after, limit);
    spaces.requireLevel(org, actor, space, 1, false);
    var archive = exams.archiveById(org, archiveId);
    require(archive != null && archive.spaceId().equals(space), 404, "归档名单不可访问");
    var rows = exams.candidates(org, archive.examId(), after, limit);
    return new Page<>(rows, rows.size() == limit ? rows.getLast().id() : null);
  }

  public Object archivedBody(String org, String actor, String space, String ref) {
    member(org, actor);
    var f = spaces.requireReference(org, actor, space, ref, 1);
    String resource = f.resourceId();
    return switch (resources.resource(org, resource).type()) {
      case "RESULT" -> store.view(store.requireRow(org, resource, "SPACE"));
      case "ATTEMPT" -> {
        var attempt = attempts.byId(org, resource);
        require(attempt != null, 404, "答卷不可用");
        yield store.answers(attempt);
      }
      case "SNAPSHOT" ->
          snapshots.view(snapshots.get(org, exams.snapshotPaper(org, resource), resource, "SPACE"));
      default -> throw new DomainException(404, "没有该类型的考试归档正文");
    };
  }

  public Attachment archivedFile(
      String org, String actor, String space, String ref, String position, String file) {
    member(org, actor);
    String resource = spaces.requireReference(org, actor, space, ref, 1).resourceId();
    var row = snapshots.get(org, exams.snapshotPaper(org, resource), resource, "SPACE");
    return snapshots.file(row, position, file, false);
  }

  private boolean canGrade(PermissionGraph g, Member m, ExamModel.Row e) {
    return g.allowsOperation(m.id(), e.contextId(), Capability.GRADE);
  }

  private void page(String after, int limit) {
    require(after != null && after.length() <= 36 && limit >= 1 && limit <= 100, 400, "分页参数不合法");
  }

  private void reason(String s, boolean needed) {
    require(
        s != null && s.length() <= 2000 && (!needed || !s.isBlank()), 400, "评分或纠错理由必填且不超过2000字");
  }

  private String optional(String s) {
    return s == null ? "" : s;
  }

  private String hash(Update in) {
    try {
      return QuestionService.hash(json.writeValueAsBytes(in));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private TaskView taskView(Task t, String examTitle) {
    return new TaskView(
        t.id(),
        t.examId(),
        t.resultId(),
        t.kind(),
        t.state(),
        t.assignmentRevision(),
        t.graderMemberId(),
        examTitle);
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Page<View> results(String org, String actor, String exam, String after, int limit) {
    page(after, limit);
    owned(org, actor, exam);
    var rows = db.results(org, exam, after, limit);
    return new Page<>(
        store.pageViews(org, rows, "BUSINESS"),
        rows.size() == limit ? rows.getLast().id() : null);
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Page<View> archivedResults(
      String org, String actor, String exam, String after, int limit) {
    page(after, limit);
    var archive = gradingArchive(org, actor, exam);
    var rows = db.archivedResults(org, exam, archive.spaceId(), after, limit);
    return new Page<>(
        store.pageViews(org, rows, "SPACE"), rows.size() == limit ? rows.getLast().id() : null);
  }

  private ExamMapper.Archive gradingArchive(String org, String actor, String exam) {
    owned(org, actor, exam);
    var archive = exams.archive(org, exam);
    require(archive != null, 404, "考试尚未归档");
    spaces.requireLevel(org, actor, archive.spaceId(), 1, false);
    return archive;
  }

  @Transactional(readOnly = true)
  public Page<Change> archivedChanges(
      String org, String actor, String exam, String result, String after, int limit) {
    page(after, limit);
    var archive = gradingArchive(org, actor, exam);
    archivedRead(archive, actor, result);
    var row = store.requireRow(org, result, "SPACE");
    require(row.examId().equals(exam), 404, "成绩不属于本场");
    return changePage(org, result, after, limit);
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public View result(String org, String actor, String exam, String result) {
    owned(org, actor, exam);
    Row r = store.requireRow(org, result);
    require(r.examId().equals(exam), 404, "成绩不属于本场");
    return store.view(r);
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<Person> candidates(
      String org, String actor, String exam, List<Coordinate> selectors, String result) {
    var e = owned(org, actor, exam);
    require(e.state().equals("PUBLISHED"), 409, "考试不允许分派");
    var archive = exams.archive(org, exam);
    if (archive != null) spaces.requireLevel(org, actor, archive.spaceId(), 1, false);
    Row target = result == null ? null : examResultRow(org, exam, result, archive);
    if (archive != null && target != null) archivedRead(archive, actor, target.id());
    var g = graph(org);
    var eligibleMembers =
        orgs.activeMembers(org).stream()
            .filter(m -> canGrade(g, m, e))
            .filter(m -> target == null || !target.ownerMemberId().equals(m.id()))
            .toList();
    return PeopleSelector.resolve(g, e.contextId(), selectors, eligibleMembers, 1000);
  }

  public List<TaskView> assign(String org, String actor, String exam, List<Assign> input) {
    require(input != null && !input.isEmpty() && input.size() <= 100, 400, "每批分派1至100份答卷");
    Set<String> seen = new HashSet<>();
    for (Assign in : input)
      require(in != null && seen.add(in.resultId()), 400, "分派项缺失或重复");
    var ids = input.stream().map(Assign::graderMemberId).distinct().toList();

    lock(org);
    var e = owned(org, actor, exam);
    require(e.state().equals("PUBLISHED"), 409, "考试不允许分派");
    var g = graph(org);
    var members = new HashMap<String, Member>();
    orgs.activeMembersByIds(org, ids).forEach(m -> members.put(m.id(), m));
    var archive = exams.archive(org, exam);
    List<Row> rows = new ArrayList<>();
    for (Assign in : input) {
      Row r = examResultRow(org, exam, in.resultId(), archive);
      require(
          r.outcome().equals("NORMAL") && r.attemptId() != null,
          404,
          "不是本场可分派答卷");
      require(
          r.revision() == in.resultRevision() && r.assignmentRevision() == in.assignmentRevision(),
          409,
          "成绩或分派已变化");
      require("GRADE".equals(in.kind()) || "CORRECTION".equals(in.kind()), 400, "分派类型非法");
      require(!in.kind().equals("GRADE") || !r.gradingState().equals("FINAL"), 409, "已完成成绩请创建纠错任务");
      require(
          !in.kind().equals("CORRECTION") || r.gradingState().equals("FINAL"), 409, "纠错只针对已完成成绩");
      reason(optional(in.reason()), in.kind().equals("CORRECTION"));
      Member grader = members.get(in.graderMemberId());
      require(
          grader != null && canGrade(g, grader, e) && !grader.id().equals(r.ownerMemberId()),
          404,
          "阅卷人不在本场有效候选中或正在批改本人答卷");
      if (archive != null) {
        require("CORRECTION".equals(in.kind()), 409, "归档后仅能分派纠错");
        correctionRead(archive, actor, r);
        correctionRead(archive, grader.accountId(), r);
      }
      rows.add(r);
    }
    // 先校验全批，再改派。更新任务引用后，旧阅卷人持有的修订便不能写入。
    List<TaskView> out = new ArrayList<>();
    for (int i = 0; i < input.size(); i++) {
      Assign in = input.get(i);
      Row r = rows.get(i);
      if (r.activeTaskId() != null)
        require(db.taskState(org, r.activeTaskId(), "REPLACED", null, null) == 1, 409, "旧分派已变化");
      Task t =
          new Task(
              id(),
              org,
              exam,
              r.id(),
              in.graderMemberId(),
              in.kind(),
              "ACTIVE",
              r.assignmentRevision() + 1,
              r.revision(),
              optional(in.reason()),
              null,
              null,
              null);
      db.insertTask(t);
      require(db.assign(org, r.id(), r.assignmentRevision(), t.id()) == 1, 409, "分派已变化");
      out.add(taskView(t, e.title()));
    }
    orgs.audit(id(), org, actor, "ASSIGN_GRADING", exam, "count=" + out.size());
    return out;
  }

  private record Gate(Member member, ExamModel.Row exam, Task task, Row result) {}

  private record Materials(AttemptModel.Row attempt, PaperSnapshotStore.Saved snapshot) {}

  /** 重试已完成的任务也要核对实际阅卷人和当前资格。 */
  private Gate gate(String org, String actor, String task) {
    Member m = member(org, actor);
    Task t = db.task(org, task);
    require(t != null && t.graderMemberId().equals(m.id()), 404, "阅卷任务不存在或不可访问");
    var archive = exams.archive(org, t.examId());
    Row r = examResultRow(org, t.examId(), t.resultId(), archive);
    if (archive != null) {
      require(t.kind().equals("CORRECTION"), 409, "原阅卷任务已结束");
      correctionRead(archive, actor, r);
    }
    var e = exam(org, t.examId());
    require(e.state().equals("PUBLISHED") && r.outcome().equals("NORMAL"), 409, "考试或成绩不允许阅卷");
    require(canGrade(graph(org), m, e) && !r.ownerMemberId().equals(m.id()), 403, "当前已无本场阅卷资格");
    return new Gate(m, e, t, r);
  }

  /** 校验当前分派，并返回本次校验过的答卷和试卷快照。 */
  private Materials requireActive(Gate gate) {
    Task t = gate.task();
    Row r = gate.result();
    require(
        t.state().equals("ACTIVE")
            && t.id().equals(r.activeTaskId())
            && t.assignmentRevision() == r.assignmentRevision(),
        409,
        "任务已改派或关闭");
    return new Materials(attempt(r), snapshot(r));
  }

  private void correctionRead(ExamMapper.Archive archive, String actor, Row r) {
    archivedRead(archive, actor, r.id());
    archivedRead(archive, actor, r.attemptId());
    archivedRead(archive, actor, r.snapshotId());
  }

  private PaperSnapshotStore.Saved snapshot(Row r) {
    String paper = exams.snapshotPaper(r.orgId(), r.snapshotId());
    require(paper != null, 404, "评分参考不可用");
    var source = resources.resource(r.orgId(), r.snapshotId());
    require(source != null, 404, "试卷不可用");
    String stage = exams.archive(r.orgId(), r.examId()) == null ? "BUSINESS" : source.stage();
    return snapshots.load(snapshots.get(r.orgId(), paper, r.snapshotId(), stage));
  }

  private AttemptModel.Row attempt(Row r) {
    var resource = resources.resource(r.orgId(), r.attemptId());
    require(
        resource != null
            && resource.available()
            && resource
                .stage()
                .equals(exams.archive(r.orgId(), r.examId()) == null ? "BUSINESS" : "SPACE"),
        404,
        "答卷不可用");
    var a = attempts.attempt(r.orgId(), r.candidateId());
    require(
        a != null
            && a.id().equals(r.attemptId())
            && (a.state().equals("SUBMITTED") || a.state().equals("AUTO_SUBMITTED")),
        409,
        "答卷尚未提交");
    return a;
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Work work(String org, String actor, String task) {
    var gate = gate(org, actor, task);
    var materials = requireActive(gate);
    Row r = gate.result();
    var saved = materials.snapshot();
    Map<String, QuestionContent> refs = new LinkedHashMap<>();
    for (var item : saved.body().items())
      refs.put(item.position(), snapshots.content(saved, item.position()));
    return new Work(
        taskView(gate.task(), gate.exam().title()),
        store.view(r),
        store.answers(materials.attempt()),
        refs,
        gate.task().reason());
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Work ownerWork(String org, String actor, String exam, String result) {
    owned(org, actor, exam);
    Row r = store.requireRow(org, result);
    require(r.examId().equals(exam), 404, "成绩不属于本场");
    var saved = snapshot(r);
    Map<String, QuestionContent> refs = new LinkedHashMap<>();
    for (var item : saved.body().items())
      refs.put(item.position(), snapshots.content(saved, item.position()));
    return new Work(
        null,
        store.view(r),
        r.attemptId() == null ? Map.of() : store.answers(attempt(r)),
        refs,
        "");
  }

  public Page<TaskView> examTasks(String org, String actor, String exam, String after, int limit) {
    page(after, limit);
    var e = owned(org, actor, exam);
    require(exams.archive(org, exam) == null, 409, "考试已归档");
    var rows = db.examTasks(org, exam, after, limit);
    return new Page<>(
        rows.stream().map(task -> taskView(task, e.title())).toList(),
        rows.size() == limit ? rows.getLast().id() : null);
  }

  @Transactional(noRollbackFor = ResultNotOpen.class)
  public Attachment personalFile(
      String org, String actor, String exam, String position, String file) {
    var p = personal(org, actor, exam);
    require(p.access().equals("DETAILS"), 403, "未开放作答详情");
    var r = examResultRow(org, exam, p.result().id());
    return snapshots.file(snapshot(r), position, file, false);
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Attachment file(
      String org, String actor, String task, String position, String file, boolean answer) {
    var materials = requireActive(gate(org, actor, task));
    return snapshots.file(materials.snapshot(), position, file, answer);
  }

  public Page<TaskView> tasks(String org, String actor, String after, int limit) {
    page(after, limit);
    var m = member(org, actor);
    var rows = db.tasks(org, m.id(), after, limit);
    return new Page<>(rows, rows.size() == limit ? rows.getLast().id() : null);
  }

  /** 按题位和子项合并评分，同一事务记录变更并重算总分。 */
  private View update(Gate gate, Update in, boolean complete) {
    require(in != null && in.scores() != null && in.scores().size() <= 5000, 400, "评分批次缺失或过多");
    Row r = gate.result();
    Task task = gate.task();
    require(
        in.assignmentRevision() == task.assignmentRevision() && in.resultRevision() == r.revision(),
        409,
        "任务或成绩修订已变化");
    reason(optional(in.reason()), task.kind().equals("CORRECTION"));
    List<Item> original = store.items(r);
    var byKey = new HashMap<List<String>, Item>();
    for (Item i : original) byKey.put(List.of(i.position(), i.leafKey()), i);
    Map<List<String>, Item> changed = new HashMap<>();
    for (Score score : in.scores()) {
      require(score != null && score.position() != null && score.leafKey() != null, 400, "计分项必填");
      var key = List.of(score.position(), score.leafKey());
      Item old = byKey.get(key);
      require(old != null && !changed.containsKey(key), 400, "计分项不存在或重复");
      BigDecimal value = PaperRules.score(score.earnedScore());
      require(value.compareTo(old.maxScore()) <= 0, 400, "得分超过满分");
      String comment = optional(score.comment());
      require(comment.length() <= 2000, 400, "评语过长");
      boolean different =
          old.earnedScore() == null
              || value.compareTo(old.earnedScore()) != 0
              || !old.comment().equals(comment);
      if (different && old.earnedScore() != null) reason(optional(in.reason()), true);
      changed.put(
          key,
          different
              ? new Item(
                  old.position(),
                  old.leafKey(),
                  old.questionType(),
                  old.sourceQuestionId(),
                  old.sourceVersionId(),
                  old.sourceSpaceId(),
                  old.sourceRefId(),
                  old.maxScore(),
                  value,
                  "MANUAL",
                  comment)
              : old);
    }
    var items =
        original.stream()
            .map(i -> changed.getOrDefault(List.of(i.position(), i.leafKey()), i))
            .toList();
    var totals = store.totals(items, r.outcome());
    if (complete) require(totals.state().equals("FINAL"), 422, "尚有未评分项，不能完成阅卷");
    else if (task.kind().equals("GRADE") && totals.state().equals("FINAL"))
      totals = new ResultStore.Totals("PARTIAL", totals.partial(), null);
    boolean corrected = r.corrected();
    for (int i = 0; i < items.size(); i++) {
      Item old = original.get(i), fresh = items.get(i);
      if (!old.equals(fresh)) {
        if (old.earnedScore() != null) corrected = true;
        db.change(
            r.orgId(),
            id(),
            r.id(),
            task.id(),
            old.position(),
            old.leafKey(),
            old.earnedScore(),
            fresh.earnedScore(),
            old.comment(),
            fresh.comment(),
            optional(in.reason()),
            r.revision() + 1);
      }
    }
    require(
        db.score(
                r.orgId(),
                r.id(),
                r.revision(),
                totals.state(),
                totals.partial(),
                totals.total(),
                store.encode(items),
                corrected,
                totals.state().equals("FINAL") ? now() : null)
            == 1,
        409,
        "成绩已变化");
    return store.view(db.result(r.orgId(), r.id()));
  }

  public View save(String org, String actor, String task, Update input) {
    lock(org);
    var gate = gate(org, actor, task);
    requireActive(gate);
    require(gate.task().kind().equals("GRADE"), 409, "纠错请一次提交完成，不分批改动正式成绩");
    var result = update(gate, input, false);
    orgs.audit(
        id(),
        org,
        actor,
        "SAVE_GRADING",
        task,
        "result=" + result.id() + "; revision=" + result.revision());
    return result;
  }

  public Record complete(String org, String actor, String task, Update input) {
    require(input != null, 400, "评分请求必填");
    String hash = hash(input);
    lock(org);
    var gate = gate(org, actor, task);
    if (gate.task().state().equals("COMPLETED")) {
      require(hash.equals(gate.task().completionHash()), 409, "与已完成的阅卷请求不同");
      return db.recordByTask(org, task);
    }
    requireActive(gate);
    var result = update(gate, input, true);
    require(
        db.taskState(org, task, "COMPLETED", hash, now()) == 1
            && db.close(org, result.id(), task) == 1,
        409,
        "任务已变化");
    db.insertRecord(
        org,
        id(),
        gate.exam().id(),
        result.id(),
        task,
        gate.member().id(),
        result.revision(),
        gate.task().kind());
    orgs.audit(
        id(),
        org,
        actor,
        "COMPLETE_GRADING",
        task,
        "result=" + result.id() + "; revision=" + result.revision());
    return db.recordByTask(org, task);
  }

  public Page<Record> records(String org, String actor, String after, int limit) {
    page(after, limit);
    var m = member(org, actor);
    var rows = db.records(org, m.id(), after, limit);
    return new Page<>(rows, rows.size() == limit ? rows.getLast().id() : null);
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public View recordResult(String org, String actor, String record) {
    var m = member(org, actor);
    Record rec = db.record(org, record);
    require(
        rec != null
            && (rec.graderMemberId().equals(m.id())
                || db.wasOrganizer(org, rec.examId(), m.id()) > 0),
        404,
        "记录不存在或不可访问");
    var archive = exams.archive(org, rec.examId());
    if (archive != null) {
      archivedRead(archive, actor, rec.resultId());
      return store.view(store.requireRow(org, rec.resultId(), "SPACE"));
    }
    var e = exam(org, rec.examId());
    require(
        owner(m, e) || (rec.graderMemberId().equals(m.id()) && canGrade(graph(org), m, e)),
        403,
        "记录不授予永久成绩读取资格");
    return store.view(store.requireRow(org, rec.resultId()));
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Page<Change> changes(
      String org, String actor, String exam, String result, String after, int limit) {
    page(after, limit);
    owned(org, actor, exam);
    Row r = store.requireRow(org, result);
    require(r.examId().equals(exam), 404, "成绩不属于本场");
    return changePage(org, result, after, limit);
  }

  private Page<Change> changePage(String org, String result, String after, int limit) {
    var rows = db.changes(org, result, after, limit);
    return new Page<>(rows, rows.size() == limit ? rows.getLast().id() : null);
  }

  public Policy policy(String org, String actor, String exam) {
    owned(org, actor, exam);
    var archive = exams.archive(org, exam);
    if (archive != null) spaces.requireLevel(org, actor, archive.spaceId(), 1, false);
    var p = db.policy(org, exam);
    return p == null ? new Policy("HIDDEN", 0) : p;
  }

  public Policy policy(String org, String actor, String exam, long revision, String mode) {
    lock(org);
    var e = owned(org, actor, exam);
    require(e.state().equals("PUBLISHED") && !now().isBefore(e.endAt()), 409, "考试结束后才可开放成绩");
    require(mode != null && Set.of("HIDDEN", "SCORE", "DETAILS").contains(mode), 400, "成绩访问档位非法");
    var archive = exams.archive(org, exam);
    if (archive != null) spaces.requireLevel(org, actor, archive.spaceId(), 2, false);
    var current = policy(org, actor, exam);
    require(current.revision() == revision, 409, "开放策略已变化");
    if (db.policy(org, exam) == null) db.insertPolicy(org, exam, mode);
    else require(db.policyUpdate(org, exam, revision, mode) == 1, 409, "开放策略已变化");
    orgs.audit(id(), org, actor, "SET_RESULT_POLICY", exam, "mode=" + mode);
    return db.policy(org, exam);
  }

  private Row examResultRow(String org, String exam, String id) {
    return examResultRow(org, exam, id, exams.archive(org, exam));
  }

  private Row examResultRow(String org, String exam, String id, ExamMapper.Archive archive) {
    var row = store.requireRow(org, id, archive == null ? "BUSINESS" : "SPACE");
    require(row.examId().equals(exam), 404, "成绩不属于本场");
    return row;
  }

  public static final class ResultNotOpen extends DomainException {
    public ResultNotOpen(int status, String message) {
      super(status, message);
    }
  }

  WrongQuestion.Captured wrongQuestion(String org, String actor, String exam, String position) {
    var personal = personal(org, actor, exam);
    require(personal.result().outcome().equals("NORMAL"), 409, "没有可标记的本人答卷");
    var parts = personal.result().items().stream().filter(item -> item.position().equals(position)).toList();
    var score = WrongQuestion.scoredWrong(parts.stream()
        .map(item -> new WrongQuestion.Score(item.earnedScore(), item.maxScore())).toList());
    boolean available = "DETAILS".equals(personal.access());
    var source = parts.getFirst();
    var reference = new WrongQuestion.QuestionRef(source.sourceQuestionId(), source.sourceVersionId(),
        source.sourceSpaceId(), source.sourceRefId(), false);
    if (available) {
      var row = examResultRow(org, exam, personal.result().id());
      var frozen = snapshot(row).body().items().stream().filter(item -> item.position().equals(position)).findFirst();
      if (frozen.isPresent()) reference = WrongQuestion.QuestionRef.from(frozen.get());
    }
    return new WrongQuestion.Captured(personal.result().id(), score, available,
        available ? personal.answers().get(position) : null, reference);
  }

  boolean notebookExamDetailsOpen(String org, String exam) {
    var activity = exams.exam(org, exam);
    var policy = db.policy(org, exam);
    return activity != null && policy != null && "DETAILS".equals(policy.mode())
        && activity.personalResultsOpenAt(now(), policy.mode());
  }

  @Transactional(noRollbackFor = ResultNotOpen.class)
  public Personal personal(String org, String actor, String exam) {
    lock(org);
    Member m = member(org, actor);
    var e = exam(org, exam);
    var c = exams.candidate(org, exam, m.id());
    require(c != null, 404, "没有本人的考试成绩");
    lifecycle.reconcileMember(org, exam, m.id());
    var policy = db.policy(org, exam);
    if (!e.personalResultsOpenAt(now(), policy == null ? null : policy.mode()))
      throw new ResultNotOpen(403, "本场成绩尚未开放");
    var found = db.byCandidate(org, c.id());
    require(found != null, 404, "成绩尚未生成");
    Row r = examResultRow(org, exam, found.id());
    require(r.ownerMemberId().equals(m.id()) && r.examId().equals(exam), 404, "成绩归属不符");
    if (!r.gradingState().equals("FINAL")) throw new ResultNotOpen(409, "本人成绩仍待评分");
    var projection =
        new PersonalResult(
            r.id(),
            r.examId(),
            r.examTitle(),
            r.outcome(),
            r.gradingState(),
            r.maxScore(),
            r.totalScore(),
            store.items(r),
            r.revision(),
            r.corrected());
    // 基础成绩与卷面、作答详情独立保留。归档详情不可用时仍可返回成绩。
    if (policy.mode().equals("SCORE")) return new Personal(projection, "SCORE", null, null);
    if (exams.archive(org, exam) != null) {
      var source = resources.resource(org, r.snapshotId());
      var answer = resources.resource(org, r.attemptId());
      if (source == null
          || !source.available()
          || (r.attemptId() != null && (answer == null || !answer.available())))
        return new Personal(projection, "SCORE", null, null);
    }
    var saved = snapshot(r);
    var questions =
        saved.body().items().stream()
            .map(i -> new AttemptModel.Item(i.position(), i.source().gradingPoints(), i.content()))
            .toList();
    return new Personal(
        projection,
        "DETAILS",
        r.attemptId() == null ? Map.of() : store.answers(attempt(r)),
        questions);
  }
}
