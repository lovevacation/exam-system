package com.lazy.examsystem.exam.service;

import static com.lazy.examsystem.common.DomainException.require;
import static com.lazy.examsystem.exam.model.ExamModel.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.*;
import com.lazy.examsystem.common.*;
import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.common.permission.PeopleSelector;
import com.lazy.examsystem.common.permission.PeopleSelector.*;
import com.lazy.examsystem.common.permission.PermissionGraph;
import com.lazy.examsystem.exam.persistence.ExamMapper;
import com.lazy.examsystem.exam.persistence.GradingMapper;
import com.lazy.examsystem.identity.service.OrganizationAccess;
import com.lazy.examsystem.paper.model.PaperSnapshotModel;
import com.lazy.examsystem.paper.persistence.PaperMapper;
import com.lazy.examsystem.paper.service.PaperSnapshotStore;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.Rows.*;
import com.lazy.examsystem.question.model.QuestionContent;
import com.lazy.examsystem.question.persistence.QuestionRows.Attachment;
import com.lazy.examsystem.question.service.QuestionService;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 管理场次配置、发布预览与冻结名单。 */
@Service
@Transactional
public class ExamService {
  private final OrganizationAccess organization;
  private final OrgMapper orgs;
  private final AttemptService attempts;
  private final Clock clock;
  private final GradingMapper grading;
  private final ExamMapper db;
  private final PaperMapper papers;
  private final SpaceMapper resources;
  private final PaperSnapshotStore snapshots;
  private final ObjectMapper json;

  @Value("${exam.exams.max-candidates:1000}")
  private int maxCandidates;

  public ExamService(
      OrganizationAccess organization,
      OrgMapper orgs,
      ExamMapper db,
      PaperMapper papers,
      SpaceMapper resources,
      PaperSnapshotStore snapshots,
      ObjectMapper json,
      AttemptService attempts,
      Clock clock,
      GradingMapper grading) {
    this.organization = organization;
    this.orgs = orgs;
    this.grading = grading;
    this.attempts = attempts;
    this.clock = clock;
    this.db = db;
    this.papers = papers;
    this.resources = resources;
    this.snapshots = snapshots;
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

  private String hash(Object value) {
    return QuestionService.hash(encode(value).getBytes(StandardCharsets.UTF_8));
  }

  private List<Coordinate> selectors(Row e) {
    try {
      return json.readValue(e.selectorsJson(), new TypeReference<List<Coordinate>>() {});
    } catch (Exception ex) {
      throw new IllegalStateException("人员坐标不可解析", ex);
    }
  }

  private PermissionGraph graph(String org) {
    return organization.graph(org);
  }

  private Member member(String org, String actor) {
    return organization.member(org, actor);
  }

  private Member organizer(String org, String actor, String context) {
    return organization.requireCapability(org, actor, context, Capability.EXAM_ORGANIZE);
  }

  private Row visible(String org, String id) {
    Row e = db.exam(org, id);
    require(e != null && !e.state().equals("DISCARDED"), 404, "考试不存在或不可访问");
    return e;
  }

  private Row owned(String org, String actor, String id) {
    return authorizedOwner(org, actor, visible(org, id));
  }

  private Row authorizedOwner(String org, String actor, Row e) {
    require(db.archive(org, e.id()) == null, 409, "考试已归档");
    Member m = organizer(org, actor, e.contextId());
    require(e.ownerMemberId().equals(m.id()), 404, "考试不存在或不可访问");
    return e;
  }

  private Row lockOwnedExam(String org, String actor, String exam) {
    require(orgs.share(org) != null, 404, "机构不存在");
    Row e = db.lock(org, exam);
    require(e != null && !e.state().equals("DISCARDED"), 404, "考试不存在或不可访问");
    return authorizedOwner(org, actor, e);
  }

  private void editable(Row e, long revision) {
    require(e.revision() == revision && e.state().equals("DRAFT"), 409, "考试状态或修订已变化");
  }

  private String phase(Row e) {
    if (!e.state().equals("PUBLISHED")) return e.state();
    LocalDateTime t = now();
    return t.isBefore(e.startAt()) ? "UPCOMING" : t.isBefore(e.endAt()) ? "RUNNING" : "ENDED";
  }

  private View view(Row e) {
    return new View(
        e.id(),
        e.contextId(),
        e.ownerMemberId(),
        e.title(),
        e.state(),
        phase(e),
        e.snapshotId(),
        e.startAt(),
        e.endAt(),
        e.durationMinutes(),
        selectors(e),
        e.revision(),
        db.count(e.orgId(), e.id()),
        e.cancellationReason(),
        e.publishedAt(),
        e.invalidationReason());
  }

  private void audit(String org, String actor, String action, String target, String detail) {
    orgs.audit(id(), org, actor, action, target, detail);
  }

  private Config normalize(String org, String actor, String context, Config c) {
    require(
        c != null && c.title() != null && !c.title().isBlank() && c.title().length() <= 200,
        400,
        "考试名称必填且不超过200字");
    require(
        c.startAt() != null
            && c.endAt() != null
            && c.startAt().isBefore(c.endAt())
            && c.durationMinutes() > 0
            && c.durationMinutes() <= 10080,
        400,
        "考试时间或时长不合法");
    require(c.snapshotId() != null && !c.snapshotId().isBlank(), 400, "请选择已保存的整卷快照");
    var coordinates = PeopleSelector.normalize(graph(org), context, c.selectors());
    selectableSnapshot(org, member(org, actor).id(), c.snapshotId(), false);
    require(c.startAt().withNano(0).isBefore(c.endAt().withNano(0)), 400, "考试时间至少间隔一秒");
    return new Config(
        c.title(),
        c.snapshotId(),
        c.startAt().withNano(0),
        c.endAt().withNano(0),
        c.durationMinutes(),
        coordinates);
  }

  private PaperSnapshotModel.Row snapshotRow(String org, String snapshot) {
    // Same-org lookup; IDs from another organization are never exposed.
    var row = resources.resource(org, snapshot);
    require(row != null && row.type().equals("SNAPSHOT"), 404, "快照不存在或不可访问");
    String paper = db.snapshotPaper(org, snapshot);
    require(paper != null, 404, "快照不存在或不可访问");
    return snapshots.get(org, paper, snapshot);
  }

  PaperSnapshotModel.Row selectableSnapshot(
      String org, String owner, String snapshot, boolean complete) {
    var row = snapshotRow(org, snapshot);
    var p = papers.paper(org, row.paperId());
    var r = resources.resource(org, row.paperId());
    require(
        p != null
            && p.ownerMemberId().equals(owner)
            && !p.state().equals("DISCARDED")
            && r != null
            && r.available()
            && r.stage().equals("BUSINESS"),
        404,
        "没有此快照的用卷资格");
    if (complete) snapshots.validate(row);
    return row;
  }

  private Row configured(Row e, Config c) {
    return new Row(
        e.id(),
        e.orgId(),
        e.contextId(),
        e.ownerMemberId(),
        c.title(),
        e.state(),
        c.snapshotId(),
        c.startAt(),
        c.endAt(),
        c.durationMinutes(),
        encode(c.selectors()),
        e.revision(),
        e.rosterDigest(),
        e.cancellationReason(),
        e.publishedAt(),
        e.createdAt(),
        e.updatedAt(),
        null);
  }

  public View create(String org, String actor, String context, Config config, String key) {
    require(key != null && !key.isBlank() && key.length() <= 100, 400, "请求键必填且不超过100字符");
    String requestHash = hash(Arrays.asList(context, config));
    lock(org);
    Member owner = organizer(org, actor, context);
    // Retry authorizes the existing exam without reimporting a now-unavailable source.
    Receipt receipt = db.receipt(org, actor, key);
    if (receipt != null) {
      require(receipt.requestHash().equals(requestHash), 409, "相同请求键的内容不同");
      return view(owned(org, actor, receipt.examId()));
    }
    Config c = normalize(org, actor, context, config);
    Row row =
        new Row(
            id(),
            org,
            context,
            owner.id(),
            c.title(),
            "DRAFT",
            c.snapshotId(),
            c.startAt(),
            c.endAt(),
            c.durationMinutes(),
            encode(c.selectors()),
            0,
            null,
            null,
            null,
            null,
            null,
            null);
    db.insert(row);
    grading.organizer(org, row.id(), owner.id());
    db.receiptInsert(org, actor, key, requestHash, row.id());
    audit(
        org, actor, "CREATE_EXAM", row.id(), "context=" + context + "; snapshot=" + c.snapshotId());
    return view(db.exam(org, row.id()));
  }

  public View configure(String org, String actor, String exam, long revision, Config config) {
    lock(org);
    Row e = owned(org, actor, exam);
    editable(e, revision);
    Config c = normalize(org, actor, e.contextId(), config);
    require(db.configure(configured(e, c)) == 1, 409, "考试已变化");
    audit(org, actor, "CONFIGURE_EXAM", exam, "revision=" + revision);
    return view(db.exam(org, exam));
  }

  /** 预览摘要绑定考试修订、选择器和名单内容，供发布时重算并确认。 */
  private Preview resolve(Row e) {
    var eligible = orgs.activeMembers(e.orgId());
    var coordinates = selectors(e);
    var candidates =
        PeopleSelector.resolve(
            graph(e.orgId()), e.contextId(), coordinates, eligible, maxCandidates);
    String digest =
        hash(
            Arrays.asList(
                e.orgId(), e.id(), e.contextId(), e.revision(), coordinates, candidates));
    return new Preview(e.revision(), digest, candidates.size(), candidates);
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Preview preview(String org, String actor, String exam, long revision) {
    Row e = owned(org, actor, exam);
    editable(e, revision);
    return resolve(e);
  }

  public View publish(String org, String actor, String exam, long revision, String expectedDigest) {
    require(expectedDigest != null && expectedDigest.length() == 64, 400, "请先预览名单并提供摘要");
    lock(org);
    Row e = owned(org, actor, exam);
    if (e.state().equals("PUBLISHED") && e.revision() == revision + 1) {
      require(expectedDigest.equals(e.rosterDigest()), 409, "与已发布名单请求不同");
      return view(e);
    }
    editable(e, revision);
    require(e.startAt().isAfter(now()), 409, "开始时间已到，请修改考试时间");
    // 用发布时的实际候选名单核对预览摘要，人员关系变化后需重新确认。
    Preview roster = resolve(e);
    require(roster.digest().equals(expectedDigest), 409, "候选名单已变化，请重新预览");
    require(roster.count() > 0, 422, "考试名单不能为空");
    selectableSnapshot(org, e.ownerMemberId(), e.snapshotId(), true);
    // 快照绑定、人员名单和发布状态一起提交，考生始终读取冻结后的同一份关系。
    db.bind(org, exam, e.snapshotId());
    for (Person p : roster.candidates())
      db.candidateInsert(
          org, id(), exam, p.memberId(), p.name(), e.snapshotId(), encode(p.sources()));
    require(db.publish(org, exam, revision, roster.digest()) == 1, 409, "考试已变化");
    audit(
        org,
        actor,
        "PUBLISH_EXAM",
        exam,
        "count=" + roster.count() + "; snapshot=" + e.snapshotId() + "; roster=" + roster.digest());
    return view(db.exam(org, exam));
  }

  @Transactional(readOnly = true)
  public View read(String org, String actor, String exam) {
    return view(owned(org, actor, exam));
  }

  private void page(String after, int limit) {
    require(after != null && after.length() <= 36 && limit >= 1 && limit <= 100, 400, "分页参数不合法");
  }

  private List<String> nodePath(PermissionGraph graph, Node node) {
    var path = new ArrayDeque<String>();
    for (var current = node; current != null; current = graph.nodes.get(current.parentId())) {
      path.addFirst(current.name());
      if (current.parentId() == null) break;
    }
    return List.copyOf(path);
  }

  @Transactional(readOnly = true)
  public List<ContextChoice> contexts(String org, String actor) {
    return contexts(org, actor, Capability.EXAM_ORGANIZE);
  }

  List<ContextChoice> contexts(String org, String actor, Capability capability) {
    var m = member(org, actor);
    var g = organization.graph(org, m.id());
    // 考试组织是上下文权限，同一成员只展开一次有效身份。
    return g.held(m.id()).stream()
        .filter(role -> g.local(role.id(), capability))
        .map(Role::nodeId)
        .distinct()
        .map(g.nodes::get)
        .map(node -> new ContextChoice(node.id(), node.name(), nodePath(g, node)))
        .sorted(
            Comparator.comparing((ContextChoice choice) -> String.join("/", choice.path()))
                .thenComparing(ContextChoice::id))
        .toList();
  }

  @Transactional(readOnly = true)
  public Page<Summary> list(
      String org, String actor, String context, boolean archived, String after, int limit) {
    page(after, limit);
    require(!archived || context != null, 400, "归档列表需要指定组织层级");
    var m = context == null ? member(org, actor) : organizer(org, actor, context);
    var g = organization.graph(org, m.id());
    var rows = db.list(org, m.id(), context, archived, after, limit);
    return new Page<>(
        rows.stream()
            .filter(e -> g.allowsOperation(m.id(), e.contextId(), Capability.EXAM_ORGANIZE))
            .toList(),
        rows.size() == limit ? rows.getLast().id() : null);
  }

  @Transactional(readOnly = true)
  public Page<CoordinateChoice> coordinateChoices(
      String org, String actor, String context, String after, int limit) {
    return coordinateChoices(org, actor, context, after, limit, Capability.EXAM_ORGANIZE);
  }

  Page<CoordinateChoice> coordinateChoices(
      String org, String actor, String context, String after, int limit, Capability capability) {
    page(after, limit);
    organization.requireCapability(org, actor, context, capability);
    var g = graph(org);
    var rows =
        g.roles.values().stream()
            .filter(Role::enabled)
            .filter(r -> g.inside(r.nodeId(), context) && r.id().compareTo(after) > 0)
            .sorted(Comparator.comparing(Role::id))
            .limit(limit)
            .map(
                r ->
                    new CoordinateChoice(
                        r.nodeId(),
                        g.nodes.get(r.nodeId()).name(),
                        r.id(),
                        r.name(),
                        r.parentRoleId(),
                        nodePath(g, g.nodes.get(r.nodeId()))))
            .toList();
    return new Page<>(rows, rows.size() == limit ? rows.getLast().roleId() : null);
  }

  @Transactional(readOnly = true)
  public Page<SnapshotChoice> snapshotChoices(
      String org, String actor, String context, String after, int limit) {
    return snapshotChoices(org, actor, context, after, limit, Capability.EXAM_ORGANIZE);
  }

  Page<SnapshotChoice> snapshotChoices(
      String org, String actor, String context, String after, int limit, Capability capability) {
    page(after, limit);
    var m = organization.requireCapability(org, actor, context, capability);
    var rows = db.snapshots(org, m.id(), after, limit);
    return new Page<>(rows, rows.size() == limit ? rows.getLast().id() : null);
  }

  @Transactional(readOnly = true)
  public PaperSnapshotModel.View snapshotChoice(
      String org, String actor, String context, String snapshot) {
    var m = organizer(org, actor, context);
    return snapshots.view(selectableSnapshot(org, m.id(), snapshot, false));
  }

  public Page<CandidateView> candidates(
      String org, String actor, String exam, String after, int limit) {
    page(after, limit);
    lock(org);
    owned(org, actor, exam);
    attempts.reconcileExam(org, exam);
    var rows = db.candidates(org, exam, after, limit);
    List<CandidateView> out = new ArrayList<>();
    for (var c : rows) {
      try {
        out.add(
            new CandidateView(
                c.id(),
                c.memberId(),
                c.memberName(),
                c.snapshotId(),
                c.participation(),
                json.readValue(c.sourcesJson(), new TypeReference<List<Coordinate>>() {})));
      } catch (Exception ex) {
        throw new IllegalStateException(ex);
      }
    }
    return new Page<>(out, rows.size() == limit ? rows.getLast().id() : null);
  }

  @Transactional(readOnly = true)
  public Page<Summary> takeoverChoices(
      String org, String actor, String context, String after, int limit) {
    page(after, limit);
    var m = organizer(org, actor, context);
    var rows = db.takeovers(org, context, m.id(), after, limit);
    return new Page<>(rows, rows.size() == limit ? rows.getLast().id() : null);
  }

  public View takeover(String org, String actor, String exam, long revision, String reason) {
    lock(org);
    Row e = visible(org, exam);
    require(db.archive(org, exam) == null, 409, "考试已归档");
    var m = organizer(org, actor, e.contextId());
    require(e.revision() == revision, 409, "考试已变化");
    require(reason != null && !reason.isBlank() && reason.length() <= 2000, 400, "接管理由必填且不超过2000字");
    if (e.ownerMemberId().equals(m.id())) return view(e);
    require(db.owner(org, exam, revision, m.id()) == 1, 409, "考试已变化");
    grading.organizer(org, exam, m.id());
    audit(
        org, actor, "TAKEOVER_EXAM", exam, "previous=" + e.ownerMemberId() + "; reason=" + reason);
    return view(db.exam(org, exam));
  }

  public View cancel(String org, String actor, String exam, long revision, String reason) {
    Row e = lockOwnedExam(org, actor, exam);
    require(reason != null && !reason.isBlank() && reason.length() <= 2000, 400, "取消原因必填且不超过2000字");
    if (e.state().equals("CANCELLED")
        && e.revision() == revision + 1
        && reason.equals(e.cancellationReason())) return view(e);
    require(e.state().equals("PUBLISHED") && e.revision() == revision, 409, "只能取消当前修订的已发布考试");
    require(now().isBefore(e.startAt()), 409, "考试已开考，结束后可标记为无效");
    require(db.state(org, exam, revision, "CANCELLED", reason) == 1, 409, "考试已变化");
    attempts.cancelExam(org, exam);
    audit(org, actor, "CANCEL_EXAM", exam, "revision=" + revision);
    return view(db.exam(org, exam));
  }

  public View invalidate(String org, String actor, String exam, long revision, String reason) {
    Row e = lockOwnedExam(org, actor, exam);
    require(reason != null && !reason.isBlank() && reason.length() <= 2000, 400, "无效原因必填且不超过2000字");
    if (e.state().equals("INVALIDATED")
        && e.revision() == revision + 1
        && reason.equals(e.invalidationReason())) return view(e);
    require(e.state().equals("PUBLISHED") && e.revision() == revision, 409, "只能标记当前修订的已发布考试");
    require(!now().isBefore(e.endAt()), 409, "考试结束后才可标记为无效");
    require(db.invalidate(org, exam, revision, reason) == 1, 409, "考试已变化");
    audit(org, actor, "INVALIDATE_EXAM", exam, "revision=" + revision + "; reason=" + reason);
    return view(db.exam(org, exam));
  }

  public void discard(String org, String actor, String exam, long revision) {
    lock(org);
    Row e = owned(org, actor, exam);
    editable(e, revision);
    require(db.state(org, exam, revision, "DISCARDED", null) == 1, 409, "考试已变化");
    audit(org, actor, "DISCARD_EXAM", exam, "revision=" + revision);
  }

  private Row boundExam(String org, String actor, String exam) {
    Row e = owned(org, actor, exam);
    require(
        !e.state().equals("DRAFT") && db.bound(org, exam, e.snapshotId()) == 1, 409, "考试尚未绑定快照");
    return e;
  }

  @Transactional(readOnly = true)
  public PaperSnapshotModel.View paper(String org, String actor, String exam) {
    Row e = boundExam(org, actor, exam);
    return snapshots.view(snapshotRow(org, e.snapshotId()));
  }

  @Transactional(readOnly = true)
  public QuestionContent answer(String org, String actor, String exam, String position) {
    Row e = boundExam(org, actor, exam);
    var row = snapshotRow(org, e.snapshotId());
    return snapshots.content(snapshots.load(org, row.paperId(), row.id()), position);
  }

  @Transactional(readOnly = true)
  public Attachment file(
      String org, String actor, String exam, String position, String file, boolean answer) {
    Row e = boundExam(org, actor, exam);
    return snapshots.file(snapshotRow(org, e.snapshotId()), position, file, answer);
  }

  // 列表只提供查分状态，打开详情时仍须校验本人归属和成绩开放档位。
  private Entry entry(Row e, Candidate c) {
    String phase = phase(e);
    var availability = ResultAvailability.NOT_OPEN;
    if (phase.equals("ENDED")) {
      var status = grading.personalStatus(e.orgId(), e.id(), c.id());
      if (status != null && e.personalResultsOpenAt(now(), status.mode())) {
        availability = "FINAL".equals(status.gradingState())
            ? ResultAvailability.AVAILABLE : ResultAvailability.PENDING;
      }
    }
    return new Entry(
        e.id(),
        e.contextId(),
        e.title(),
        e.state(),
        phase,
        e.startAt(),
        e.endAt(),
        e.durationMinutes(),
        c.id(),
        c.participation(),
        availability);
  }

  public Page<Entry> mine(String org, String actor, String after, int limit) {
    lock(org);
    page(after, limit);
    Member m = member(org, actor);
    var rows = db.mine(org, m.id(), after, limit);
    rows.forEach(e -> attempts.reconcileMember(org, e.id(), m.id()));
    var out =
        rows.stream()
            .map(e -> entry(db.exam(org, e.id()), db.candidate(org, e.id(), m.id())))
            .toList();
    return new Page<>(out, rows.size() == limit ? rows.getLast().id() : null);
  }

  public Entry myEntry(String org, String actor, String exam) {
    lock(org);
    Member m = member(org, actor);
    Row e = visible(org, exam);
    Candidate c = db.candidate(org, exam, m.id());
    require(c != null && e.hasCandidateEntries(), 404, "没有本人的考试记录");
    attempts.reconcileMember(org, exam, m.id());
    return entry(e, db.candidate(org, exam, m.id()));
  }
}
