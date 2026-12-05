package com.lazy.examsystem.paper.service;

import static com.lazy.examsystem.common.DomainException.require;
import static com.lazy.examsystem.paper.model.PaperModel.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.*;
import com.lazy.examsystem.common.*;
import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.common.permission.PermissionGraph;
import com.lazy.examsystem.exam.persistence.ExamMapper;
import com.lazy.examsystem.identity.service.OrganizationAccess;
import com.lazy.examsystem.exam.selection.QuestionSelection;
import com.lazy.examsystem.paper.domain.PaperRules;
import com.lazy.examsystem.paper.domain.WeightedMatcher;
import com.lazy.examsystem.paper.model.PaperModel;
import com.lazy.examsystem.paper.model.PaperSnapshotModel;
import com.lazy.examsystem.paper.persistence.PaperMapper;
import com.lazy.examsystem.paper.persistence.PaperRows;
import com.lazy.examsystem.paper.persistence.PaperRows.Paper;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.Rows.Member;
import com.lazy.examsystem.persistence.SpaceRows.*;
import com.lazy.examsystem.question.model.QuestionContent;
import com.lazy.examsystem.question.model.QuestionContent.*;
import com.lazy.examsystem.question.persistence.QuestionCatalog;
import com.lazy.examsystem.question.persistence.QuestionRows;
import com.lazy.examsystem.question.persistence.QuestionRows.*;
import com.lazy.examsystem.question.service.QuestionService;
import com.lazy.examsystem.space.service.SpaceAccess;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 管理组卷草稿、自动抽题和整卷快照提交。 */
@Service
@Transactional
public class PaperService {
  private final OrganizationAccess organization;
  private final OrgMapper orgs;
  private final SpaceMapper spaces;
  private final PaperMapper db;
  private final ExamMapper exams;
  private final QuestionCatalog questions;
  private final SpaceAccess access;
  private final ObjectMapper json;
  private final PaperSnapshotStore snapshots;
  private final QuestionService questionService;
  private final QuestionSelection selection;
  private final SecureRandom seeds = new SecureRandom();

  @Value("${exam.papers.max-candidates:1000}")
  private int maxCandidates;

  @Value("${exam.papers.max-json-bytes:1048576}")
  private int maxJsonBytes;

  @Value("${exam.papers.max-candidate-body-bytes:16777216}")
  private long maxCandidateBodyBytes;

  public PaperService(
      OrganizationAccess organization,
      OrgMapper orgs,
      SpaceMapper spaces,
      PaperMapper db,
      ExamMapper exams,
      QuestionCatalog questions,
      SpaceAccess access,
      ObjectMapper json,
      PaperSnapshotStore snapshots,
      QuestionService questionService, QuestionSelection selection) {
    this.organization = organization;
    this.orgs = orgs;
    this.spaces = spaces;
    this.db = db;
    this.exams = exams;
    this.questions = questions;
    this.access = access;
    this.snapshots = snapshots;
    this.questionService = questionService;
    this.selection = selection;
    this.json = json.copy().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
  }

  public record ItemView(
      String position, Selection selection, PublicContent content, String issue) {}

  public record View(
      String id,
      String ownerMemberId,
      String title,
      String state,
      long revision,
      BigDecimal maxScore,
      Structure structure,
      Map<String, Selection> selections,
      List<ItemView> items,
      Generation lastGeneration,
      String latestSnapshotId) {}

  public record Page<T>(List<T> items, String nextCursor) {}

  public record TransferCandidate(String id, String name) {}

  private record Loaded(
      QuestionRows.Head head,
      String versionId,
      String spaceId,
      String refId,
      PublicContent content) {}

  private record Plan(
      Preview preview,
      Map<String, Selection> fixed,
      Map<String, Map<String, Candidate>> candidates,
      Map<String, Map<String, Map<String, BigDecimal>>> points,
      WeightedMatcher.Result result,
      String selectionStrategy) {}

  private static String id() {
    return UUID.randomUUID().toString();
  }

  private String encode(Object object) {
    try {
      String encoded = json.writeValueAsString(object);
      require(encoded.getBytes(StandardCharsets.UTF_8).length <= maxJsonBytes, 400, "试卷数据超过同步容量限制");
      return encoded;
    } catch (DomainException e) {
      throw e;
    } catch (Exception e) {
      throw new DomainException(400, "试卷数据无法编码");
    }
  }

  private <T> T decode(String input, Class<T> type) {
    try {
      return json.readValue(input, type);
    } catch (Exception e) {
      throw new IllegalStateException("保存的试卷结构不可解析", e);
    }
  }

  private Map<String, Selection> selections(Paper p) {
    try {
      return new LinkedHashMap<>(
          json.readValue(p.selectionsJson(), new TypeReference<Map<String, Selection>>() {}));
    } catch (Exception e) {
      throw new IllegalStateException("保存的题项不可解析", e);
    }
  }

  private Structure structure(Paper p) {
    return decode(p.structureJson(), Structure.class);
  }

  private Member member(String org, String actor) {
    return organization.member(org, actor);
  }

  private PermissionGraph graph(String org) {
    return organization.graph(org);
  }

  private Member assembler(String org, String actor) {
    return organization.requireCapability(org, actor, null, Capability.PAPER_ASSEMBLE);
  }

  private void lock(String org) {
    require(orgs.lock(org) != null, 404, "机构不存在");
  }

  private Paper owned(String org, String actor, String paper) {
    Member m = assembler(org, actor);
    Paper p = db.paper(org, paper);
    require(
        p != null && !p.state().equals("DISCARDED") && p.ownerMemberId().equals(m.id()),
        404,
        "试卷不存在或不属于当前负责人");
    var resource = spaces.resource(org, paper);
    require(
        resource != null
            && resource.available()
            && resource.type().equals("PAPER")
            && resource.stage().equals("BUSINESS"),
        404,
        "试卷业务访问关系已结束");
    return p;
  }

  private Paper editable(String org, String actor, String paper, long revision) {
    Paper p = owned(org, actor, paper);
    require(p.state().equals("DRAFT") && p.revision() == revision, 409, "试卷状态或修订已变化");
    return p;
  }

  private void title(String title) {
    require(title != null && !title.isBlank() && title.length() <= 200, 400, "试卷标题必填且不超过200字符");
  }

  private void audit(String org, String actor, String action, String target, String detail) {
    orgs.audit(id(), org, actor, action, target, detail);
  }

  private void write(
      Paper p,
      String title,
      String state,
      Structure structure,
      Map<String, Selection> picks,
      Generation generation) {
    require(
        db.update(
                p.orgId(),
                p.id(),
                p.revision(),
                title,
                state,
                encode(structure),
                encode(picks),
                generation == null ? null : encode(generation),
                PaperRules.total(PaperRules.positions(structure)))
            == 1,
        409,
        "试卷版本冲突");
  }

  public View create(String org, String actor, String title, String key) {
    lock(org);
    Member owner = assembler(org, actor);
    title(title);
    require(key != null && !key.isBlank() && key.length() <= 100, 400, "需要有效Idempotency-Key");
    String hash = QuestionService.hash(title.getBytes(StandardCharsets.UTF_8));
    var previous = db.receipt(org, actor, key);
    if (previous != null) {
      require(previous.requestHash().equals(hash), 409, "幂等键已用于不同请求");
      return view(org, actor, owned(org, actor, previous.paperId()));
    }
    String id = id();
    db.register(org, id);
    db.insert(org, id, owner.id(), title, encode(new Structure(List.of(), List.of())));
    db.receiptInsert(org, actor, key, hash, id);
    audit(org, actor, "CREATE_PAPER", id, "title=" + title);
    return view(org, actor, owned(org, actor, id));
  }

  @Transactional(readOnly = true)
  public Page<PaperRows.Summary> list(String org, String actor, String after, int limit) {
    Member owner = assembler(org, actor);
    require(after != null && after.length() <= 36 && limit >= 1 && limit <= 100, 400, "分页参数非法");
    var rows = db.list(org, owner.id(), after, limit + 1);
    boolean more = rows.size() > limit;
    var selected = more ? rows.subList(0, limit) : rows;
    return new Page<>(selected, more ? selected.getLast().id() : null);
  }

  @Transactional(readOnly = true)
  public View read(String org, String actor, String paper) {
    return view(org, actor, owned(org, actor, paper));
  }

  private View view(String org, String actor, Paper p) {
    Map<String, Selection> picks = selections(p);
    Structure structure = structure(p);
    List<ItemView> items = new ArrayList<>();
    Map<String, PaperSnapshotStore.Saved> saved = new HashMap<>();
    for (Position position : PaperRules.positions(structure)) {
      Selection selected = picks.get(position.key());
      if (selected == null) continue;
      try {
        items.add(
            new ItemView(
                position.key(),
                selected,
                workingBody(org, actor, p, position.key(), selected, saved),
                null));
      } catch (DomainException e) {
        if (e.status() != 403 && e.status() != 404 && e.status() != 409) throw e;
        items.add(new ItemView(position.key(), selected, null, "SOURCE_UNAVAILABLE"));
      }
    }
    return new View(
        p.id(),
        p.ownerMemberId(),
        p.title(),
        p.state(),
        p.revision(),
        p.maxScore(),
        structure,
        Map.copyOf(picks),
        List.copyOf(items),
        p.generationJson() == null ? null : decode(p.generationJson(), Generation.class),
        p.latestSnapshotId());
  }

  private PaperSnapshotStore.Saved bound(
      String org,
      Paper p,
      String position,
      Selection selection,
      Map<String, PaperSnapshotStore.Saved> cache) {
    var saved =
        cache.computeIfAbsent(selection.contentSnapshotId(), id -> snapshots.load(org, p.id(), id));
    snapshots.boundItem(saved, position, selection);
    return saved;
  }

  private PublicContent workingBody(
      String org,
      String actor,
      Paper p,
      String position,
      Selection selection,
      Map<String, PaperSnapshotStore.Saved> cache) {
    if (selection.contentSnapshotId() != null)
      return snapshots
          .boundItem(bound(org, p, position, selection, cache), position, selection)
          .content();
    Loaded q = load(org, actor, selection.spaceId(), selection.refId(), selection.versionId());
    require(q.head().id().equals(selection.questionId()), 404, "题目关联失效");
    return q.content();
  }

  private List<Source> sources(Structure structure, Group group) {
    return group.sources() == null ? PaperModel.list(structure.sources()) : group.sources();
  }

  private void validateSource(String org, String actor, Source source) {
    Space space = spaces.space(org, source.spaceId());
    require(space != null && space.status() != Status.DELETED, 404, "来源空间不可用");
    if (source.directoryId() != null)
      require(
          spaces.directory(org, source.spaceId(), source.directoryId()) != null, 404, "来源目录不属于该空间");
    if (source.weight().signum() > 0) access.requireLevel(org, actor, source.spaceId(), 1, false);
  }

  public View update(
      String org,
      String actor,
      String paper,
      long revision,
      String title,
      Structure next,
      boolean clearAffected) {
    lock(org);
    Paper p = editable(org, actor, paper, revision);
    title(title);
    List<Position> positions = PaperRules.positions(next);
    for (Source s : PaperModel.list(next.sources())) validateSource(org, actor, s);
    for (Position position : positions)
      for (Source s : PaperModel.list(position.group().sources())) validateSource(org, actor, s);
    Map<String, Position> oldPositions = new HashMap<>();
    for (Position old : PaperRules.positions(structure(p))) oldPositions.put(old.key(), old);
    Map<String, Position> nextPositions = new HashMap<>();
    positions.forEach(pos -> nextPositions.put(pos.key(), pos));
    Map<String, Selection> selected = selections(p);
    for (String key : new ArrayList<>(selected.keySet())) {
      Position before = oldPositions.get(key), after = nextPositions.get(key);
      if (after == null || before == null || !PaperRules.sameRule(before.group(), after.group())) {
        require(clearAffected, 409, "结构变更影响已填题，请明确允许清除受影响题位");
        selected.remove(key);
      }
    }
    write(p, title, "DRAFT", next, selected, null);
    audit(
        org,
        actor,
        "UPDATE_PAPER_STRUCTURE",
        paper,
        "revision=" + revision + "; clearAffected=" + clearAffected);
    return view(org, actor, db.paper(org, paper));
  }

  private Position position(Paper p, String key) {
    return PaperRules.positions(structure(p)).stream()
        .filter(pos -> pos.key().equals(key))
        .findFirst()
        .orElseThrow(() -> new DomainException(404, "题位不存在"));
  }

  private Loaded load(String org, String actor, String space, String ref, String version) {
    var f = access.requireReference(org, actor, space, ref, 1);
    require(spaces.resource(org, f.resourceId()).type().equals("QUESTION"), 404, "不是题目引用");
    var h = questions.head(org, f.resourceId());
    require(h != null, 404, "题目不存在");
    require(h.state().equals("ACTIVE"), 409, "题目已停用");
    String body = questions.body(org, h.id(), version);
    require(body != null, 404, "选定版本不存在或不属于该题目");
    return new Loaded(h, version, space, ref, decode(body, PublicContent.class));
  }

  private Map<String, BigDecimal> compatible(Group group, Loaded q) {
    require(
        PaperRules.matches(group, q.content().type(), q.content().tags(), q.content().difficulty()),
        400,
        "题目不符合题组的题型、标签或难度");
    return PaperRules.grading(group, q.content());
  }

  public View manual(
      String org,
      String actor,
      String paper,
      long revision,
      String position,
      String space,
      String ref,
      String version,
      boolean locked) {
    lock(org);
    Paper p = editable(org, actor, paper, revision);
    Position slot = position(p, position);
    Loaded q = load(org, actor, space, ref, version);
    Map<String, Selection> selected = selections(p);
    require(
        selected.entrySet().stream()
            .noneMatch(
                e ->
                    !e.getKey().equals(position)
                        && e.getValue().questionId().equals(q.head().id())),
        409,
        "同一逻辑题不能重复填入试卷");
    var points = compatible(slot.group(), q);
    selected.put(
        position,
        new Selection(q.head().id(), version, space, ref, Origin.MANUAL, locked, null, points));
    write(p, p.title(), "DRAFT", structure(p), selected, null);
    audit(
        org,
        actor,
        "MANUAL_FILL_PAPER",
        paper,
        "position=" + position + "; question=" + q.head().id() + "; version=" + version);
    return view(org, actor, db.paper(org, paper));
  }

  public View itemLock(
      String org, String actor, String paper, long revision, String position, boolean locked) {
    lock(org);
    Paper p = editable(org, actor, paper, revision);
    position(p, position);
    Map<String, Selection> selected = selections(p);
    Selection s = selected.get(position);
    require(s != null, 409, "空题位不能锁定");
    selected.put(
        position,
        new Selection(
            s.questionId(),
            s.versionId(),
            s.spaceId(),
            s.refId(),
            s.origin(),
            locked,
            s.sourceWeight(),
            s.gradingPoints(),
            s.contentSnapshotId()));
    write(p, p.title(), "DRAFT", structure(p), selected, null);
    audit(org, actor, "LOCK_PAPER_ITEM", paper, "position=" + position + "; locked=" + locked);
    return view(org, actor, db.paper(org, paper));
  }

  public View clear(String org, String actor, String paper, long revision, String position) {
    lock(org);
    Paper p = editable(org, actor, paper, revision);
    position(p, position);
    Map<String, Selection> selected = selections(p);
    selected.remove(position);
    write(p, p.title(), "DRAFT", structure(p), selected, null);
    audit(org, actor, "CLEAR_PAPER_ITEM", paper, "position=" + position);
    return view(org, actor, db.paper(org, paper));
  }

  private Map<String, Map<String, BigDecimal>> validateFixed(
      String org, String actor, Paper p, List<Position> positions, Map<String, Selection> fixed) {
    Map<String, Map<String, BigDecimal>> out = new HashMap<>();
    Set<String> unique = new HashSet<>();
    Map<String, PaperSnapshotStore.Saved> cache = new HashMap<>();
    for (Position pos : positions) {
      Selection s = fixed.get(pos.key());
      if (s == null) continue;
      require(unique.add(s.questionId()), 409, "试卷中有重复逻辑题");
      PublicContent content = workingBody(org, actor, p, pos.key(), s, cache);
      require(
          PaperRules.matches(pos.group(), content.type(), content.tags(), content.difficulty()),
          400,
          "题位内容不符合结构");
      var points = PaperRules.grading(pos.group(), content);
      require(points.equals(s.gradingPoints()), 409, "计分配置已变化，需要重新选题");
      out.put(pos.key(), points);
    }
    return out;
  }

  private Plan plan(String org, String actor, Paper p, FillMode mode, long seed, String strategyId) {
    var strategy = selection.paper(strategyId);
    require(mode != null, 400, "填充模式必填");
    Structure structure = structure(p);
    List<Position> positions = PaperRules.positions(structure);
    Map<String, Selection> fixed = selections(p);
    if (mode == FillMode.REPLACE_UNLOCKED) fixed.entrySet().removeIf(e -> !e.getValue().locked());
    validateFixed(org, actor, p, positions, fixed);
    Set<String> used = new HashSet<>();
    fixed.values().forEach(s -> used.add(s.questionId()));
    Map<String, Map<String, Candidate>> edges = new TreeMap<>();
    Map<String, Map<String, Map<String, BigDecimal>>> points = new TreeMap<>();
    Map<String, List<QuestionRows.Summary>> pools = new HashMap<>();
    Map<String, PublicContent> bodies = new HashMap<>();
    Set<String> uniqueCandidates = new HashSet<>();
    long bodyBytes = 0;
    int edgeCount = 0;
    for (Position position : positions) {
      if (fixed.containsKey(position.key())) continue;
      Group group = position.group();
      Map<String, Candidate> candidates = new TreeMap<>();
      Map<String, Map<String, BigDecimal>> grading = new TreeMap<>();
      for (Source source : sources(structure, group)) {
        if (source.weight().signum() == 0) continue;
        validateSource(org, actor, source);
        String cacheKey =
            encode(
                Arrays.asList(
                    source.spaceId(),
                    source.directoryId(),
                    group.type(),
                    group.difficulty(),
                    PaperModel.list(group.tags()).stream().sorted().toList()));
        List<QuestionRows.Summary> pool = pools.get(cacheKey);
        if (pool == null) {
          pool =
              questions.list(
                  org,
                  List.of(source.spaceId()),
                  source.directoryId(),
                  group.type().name(),
                  "ACTIVE",
                  group.difficulty() == null ? null : group.difficulty().name(),
                  null,
                  null,
                  PaperModel.list(group.tags()).stream().map(this::tagPattern).toList(),
                  "",
                  maxCandidates + 1);
          require(pool.size() <= maxCandidates, 422, "来源候选过多，请缩小空间、目录或题型范围");
          pools.put(cacheKey, pool);
        }
        for (var candidate : pool) {
          if (used.contains(candidate.questionId())) continue;
          List<String> tags = Arrays.asList(decode(candidate.tagsJson(), String[].class));
          Difficulty difficulty =
              candidate.difficulty() == null ? null : Difficulty.valueOf(candidate.difficulty());
          if (!PaperRules.matches(group, Type.valueOf(candidate.type()), tags, difficulty))
            continue;
          Map<String, BigDecimal> score;
          if (group.type() != Type.FILL
              && group.type() != Type.MATCH
              && group.type() != Type.COMPOSITE) {
            try {
              score = PaperRules.scalarGrading(group);
            } catch (DomainException e) {
              if (e.status() == 400) continue;
              throw e;
            }
          } else {
            PublicContent content = bodies.get(candidate.versionId());
            if (content == null) {
              String raw = questions.body(org, candidate.questionId(), candidate.versionId());
              require(raw != null, 409, "候选版本不可用");
              bodyBytes += raw.getBytes(StandardCharsets.UTF_8).length;
              require(bodyBytes <= maxCandidateBodyBytes, 422, "复杂题候选内容超过同步容量，请缩小来源");
              content = decode(raw, PublicContent.class);
              bodies.put(candidate.versionId(), content);
            }
            try {
              score = PaperRules.grading(group, content);
            } catch (DomainException e) {
              if (e.status() == 400) continue;
              throw e;
            }
          }
          Candidate edge =
              new Candidate(
                  candidate.questionId(),
                  candidate.versionId(),
                  source.spaceId(),
                  candidate.refId(),
                  Type.valueOf(candidate.type()),
                  tags,
                  difficulty,
                  source.weight());
          Candidate old = candidates.get(edge.questionId());
          if (old == null
              || edge.weight().compareTo(old.weight()) > 0
              || edge.weight().compareTo(old.weight()) == 0
                  && edge.refId().compareTo(old.refId()) < 0) {
            candidates.put(edge.questionId(), edge);
            grading.put(edge.questionId(), score);
          }
          uniqueCandidates.add(edge.questionId());
          require(uniqueCandidates.size() <= maxCandidates, 422, "全卷候选过多，请缩小来源范围");
        }
      }
      edgeCount += candidates.size();
      require(edgeCount <= 20000, 422, "候选关系超过同步上限，请缩小来源");
      edges.put(position.key(), candidates);
      points.put(position.key(), grading);
    }
    Map<String, List<WeightedMatcher.Edge>> graph = new TreeMap<>();
    Map<String, Integer> counts = new TreeMap<>();
    for (var entry : edges.entrySet()) {
      graph.put(
          entry.getKey(),
          entry.getValue().values().stream()
              .map(c -> new WeightedMatcher.Edge(c.questionId(), c.weight().doubleValue()))
              .toList());
      counts.put(entry.getKey(), entry.getValue().size());
    }
    String digest = poolDigest(edges, strategy.id());
    WeightedMatcher.Result result = strategy.select(Map.copyOf(graph), seed);
    // 即使更换策略，也只接受合法候选、唯一题目和完整的题位分配状态。
    require(result != null && result.assignments() != null && result.unfilled() != null,
        422, "选题策略未返回组卷结果");
    var covered = new HashSet<>(result.assignments().keySet());
    var unmatched = new HashSet<>(result.unfilled());
    require(Collections.disjoint(covered, unmatched)
        && unmatched.size() == result.unfilled().size(), 422, "选题策略返回了重复题位");
    covered.addAll(unmatched);
    require(covered.equals(edges.keySet()) &&
        new HashSet<>(result.assignments().values()).size() == result.assignments().size() &&
        result.assignments().entrySet().stream()
            .allMatch(entry -> edges.get(entry.getKey()).containsKey(entry.getValue())),
        422, "选题策略返回了无效的题位或候选");
    Preview preview =
        new Preview(
            seed,
            digest,
            result.feasible(),
            edges.size(),
            uniqueCandidates.size(),
            counts,
            result.unfilled());
    return new Plan(preview, fixed, edges, points, result, strategy.id());
  }

  private String tagPattern(String tag) {
    return "%" + encode(tag).replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
  }

  private String poolDigest(Map<String, Map<String, Candidate>> edges, String strategy) {
    try {
      var digest = java.security.MessageDigest.getInstance("SHA-256");
      // 兼容默认策略的已有预览摘要。其他策略的摘要与策略编号绑定。
      if (!QuestionSelection.WEIGHTED_MATCHING.equals(strategy)) {
        digest.update(encode(strategy).getBytes(StandardCharsets.UTF_8));
        digest.update((byte) '\n');
      }
      int count = 0;
      for (var e : edges.entrySet()) {
        digest.update(encode(e.getKey()).getBytes(StandardCharsets.UTF_8));
        for (Candidate candidate : e.getValue().values()) {
          require(++count <= 20000, 422, "候选关系超过同步上限，请缩小来源");
          digest.update(encode(candidate).getBytes(StandardCharsets.UTF_8));
          digest.update((byte) '\n');
        }
      }
      return HexFormat.of().formatHex(digest.digest());
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  @Transactional(readOnly = true)
  public Preview preview(
      String org, String actor, String paper, long revision, FillMode mode, Long seed) {
    return preview(org, actor, paper, revision, mode, seed, null);
  }

  @Transactional(readOnly = true)
  public Preview preview(
      String org, String actor, String paper, long revision, FillMode mode, Long seed, String strategy) {
    Paper p = editable(org, actor, paper, revision);
    return plan(org, actor, p, mode, seed == null ? seeds.nextLong() : seed, strategy).preview();
  }

  /** 重算预览候选池，所有待填题位均可匹配后才写入抽题结果。 */
  public View fill(
      String org,
      String actor,
      String paper,
      long revision,
      FillMode mode,
      Long seed,
      String expectedDigest) {
    return fill(org, actor, paper, revision, mode, seed, expectedDigest, null);
  }

  public View fill(
      String org, String actor, String paper, long revision, FillMode mode, Long seed,
      String expectedDigest, String strategy) {
    lock(org);
    Paper p = editable(org, actor, paper, revision);
    Plan plan = plan(org, actor, p, mode, seed == null ? seeds.nextLong() : seed, strategy);
    require(
        expectedDigest == null || expectedDigest.equals(plan.preview().poolDigest()),
        409,
        "候选池已变化，请重新预览");
    require(
        plan.result().feasible(),
        422,
        "候选不足或约束冲突，无法完整填充：" + String.join(",", plan.preview().unfilledPositions()));
    if (plan.preview().pendingCount() == 0) return view(org, actor, p);
    Map<String, Selection> selected = new LinkedHashMap<>(plan.fixed());
    List<Pick> trace = new ArrayList<>();
    for (String position : new TreeSet<>(plan.result().assignments().keySet())) {
      String id = plan.result().assignments().get(position);
      Candidate c = plan.candidates().get(position).get(id);
      Selection s =
          new Selection(
              c.questionId(),
              c.versionId(),
              c.spaceId(),
              c.refId(),
              Origin.RANDOM,
              false,
              c.weight(),
              plan.points().get(position).get(id));
      selected.put(position, s);
      trace.add(new Pick(position, s));
    }
    Generation generation =
        new Generation(plan.preview().seed(), mode, plan.preview().poolDigest(), trace, plan.selectionStrategy());
    write(p, p.title(), "DRAFT", structure(p), selected, generation);
    audit(
        org,
        actor,
        "RANDOM_FILL_PAPER",
        paper,
        "seed="
            + generation.seed()
            + "; pool="
            + generation.poolDigest()
            + "; count="
            + trace.size());
    return view(org, actor, db.paper(org, paper));
  }

  private View saveSnapshot(
      String org,
      String actor,
      Paper p,
      String title,
      Structure structure,
      Map<String, Selection> selected,
      Map<String, QuestionContent> supplied,
      String submissionHash) {
    var snapshot =
        snapshots.capture(org, actor, p, title, structure, selected, supplied, submissionHash);
    var body = snapshots.body(snapshot);
    write(
        p,
        title,
        "COMPLETED",
        structure,
        body.selections(),
        p.generationJson() == null ? null : decode(p.generationJson(), Generation.class));
    db.latestSnapshot(org, p.id(), snapshot.id());
    audit(
        org,
        actor,
        "SAVE_PAPER_SNAPSHOT",
        snapshot.id(),
        "paper="
            + p.id()
            + "; snapshotNo="
            + snapshot.snapshotNo()
            + "; fromRevision="
            + p.revision());
    return view(org, actor, db.paper(org, p.id()));
  }

  @Transactional(readOnly = true)
  public PaperSnapshotModel.EditorDraft snapshotDraft(String org, String actor, String paper) {
    Paper p = owned(org, actor, paper);
    List<PaperSnapshotModel.SubmittedItem> items = new ArrayList<>();
    Map<String, PaperSnapshotStore.Saved> cache = new HashMap<>();
    Map<String, Selection> selected = selections(p);
    for (Position position : PaperRules.positions(structure(p))) {
      Selection s = selected.get(position.key());
      if (s == null) continue;
      QuestionContent content;
      if (s.contentSnapshotId() != null)
        content = snapshots.content(bound(org, p, position.key(), s, cache), position.key());
      else {
        Loaded q = load(org, actor, s.spaceId(), s.refId(), s.versionId());
        require(q.head().id().equals(s.questionId()), 404, "题目关联失效");
        var v = questions.version(org, s.questionId(), s.versionId());
        content = QuestionContent.combine(q.content(), decode(v.answersJson(), Answers.class));
      }
      items.add(
          new PaperSnapshotModel.SubmittedItem(
              position.key(), s.questionId(), s.versionId(), s.spaceId(), s.refId(), content));
    }
    var submission = new PaperSnapshotModel.Submission(p.title(), structure(p), items);
    snapshots.submissionHash(submission);
    return new PaperSnapshotModel.EditorDraft(p.revision(), submission);
  }

  public View complete(String org, String actor, String paper, long revision) {
    lock(org);
    Paper p = owned(org, actor, paper);
    if (p.state().equals("COMPLETED")
        && p.revision() == revision + 1
        && p.latestSnapshotId() != null) return view(org, actor, p);
    require(p.state().equals("DRAFT") && p.revision() == revision, 409, "试卷状态或修订已变化");
    return saveSnapshot(org, actor, p, p.title(), structure(p), selections(p), null, "FRAMEWORK");
  }

  /** 同一修订的相同整卷提交可重试，已保存快照内容由请求摘要确认。 */
  public PaperSnapshotModel.View submitSnapshot(
      String org,
      String actor,
      String paper,
      long revision,
      PaperSnapshotModel.Submission submission) {
    lock(org);
    Paper p = owned(org, actor, paper);
    require(submission != null, 400, "整卷数据必填");
    String hash = snapshots.submissionHash(submission);
    if (p.state().equals("COMPLETED")
        && p.revision() == revision + 1
        && p.latestSnapshotId() != null) {
      var existing = snapshots.get(org, paper, p.latestSnapshotId());
      require(existing.submissionHash().equals(hash), 409, "同一修订的提交内容与已保存快照不同");
      return snapshots.view(existing);
    }
    require(p.state().equals("DRAFT") && p.revision() == revision, 409, "试卷状态或修订已变化");
    title(submission.title());
    PaperRules.positions(submission.structure());
    require(submission.items() != null && submission.items().size() <= 200, 400, "整卷题项缺失或过多");
    Map<String, Selection> selected = new LinkedHashMap<>();
    Map<String, QuestionContent> contents = new LinkedHashMap<>();
    Map<String, Selection> previous = selections(p);
    for (var item : submission.items()) {
      require(
          item != null
              && item.position() != null
              && item.questionId() != null
              && item.versionId() != null
              && item.spaceId() != null
              && item.refId() != null
              && item.content() != null,
          400,
          "题项须同时提供来源和真实内容");
      Selection fresh =
          new Selection(
              item.questionId(),
              item.versionId(),
              item.spaceId(),
              item.refId(),
              Origin.MANUAL,
              true,
              null,
              Map.of());
      Selection old = previous.get(item.position());
      if (PaperSnapshotStore.sameSource(old, fresh)) fresh = old;
      require(selected.putIfAbsent(item.position(), fresh) == null, 400, "提交题位重复");
      contents.put(item.position(), item.content());
    }
    saveSnapshot(
        org, actor, p, submission.title(), submission.structure(), selected, contents, hash);
    return snapshots.view(snapshots.get(org, paper, db.paper(org, paper).latestSnapshotId()));
  }

  @Transactional(readOnly = true)
  public List<PaperSnapshotModel.Info> snapshotList(
      String org, String actor, String paper, int after, int limit) {
    owned(org, actor, paper);
    return snapshots.list(org, paper, after, limit);
  }

  @Transactional(readOnly = true)
  public PaperSnapshotModel.View snapshot(String org, String actor, String paper, String snapshot) {
    owned(org, actor, paper);
    return snapshots.view(snapshots.get(org, paper, snapshot));
  }

  @Transactional(readOnly = true)
  public QuestionContent snapshotAnswer(
      String org, String actor, String paper, String snapshot, String position) {
    owned(org, actor, paper);
    return snapshots.content(snapshots.load(org, paper, snapshot), position);
  }

  @Transactional(readOnly = true)
  public Attachment snapshotFile(
      String org,
      String actor,
      String paper,
      String snapshot,
      String position,
      String file,
      boolean answer) {
    owned(org, actor, paper);
    return snapshots.file(snapshots.get(org, paper, snapshot), position, file, answer);
  }

  @Transactional(readOnly = true)
  public QuestionService.VersionView source(
      String org, String actor, String paper, String snapshot, String position) {
    Paper p = owned(org, actor, paper);
    Selection selection =
        snapshot == null
            ? selections(p).get(position)
            : snapshots.body(snapshots.get(org, paper, snapshot)).selections().get(position);
    require(selection != null, 404, "题位不存在");
    return questionService.read(
        org, actor, selection.spaceId(), selection.refId(), selection.versionId(), false);
  }

  public View reopen(String org, String actor, String paper, long revision) {
    lock(org);
    Paper p = owned(org, actor, paper);
    require(p.state().equals("COMPLETED") && p.revision() == revision, 409, "试卷状态或修订已变化");
    write(p, p.title(), "DRAFT", structure(p), selections(p), null);
    audit(org, actor, "REOPEN_PAPER", paper, "revision=" + revision);
    return view(org, actor, db.paper(org, paper));
  }

  public void transfer(String org, String actor, String paper, long revision, String member) {
    lock(org);
    Paper p = owned(org, actor, paper);
    require(p.revision() == revision, 409, "试卷已变化");
    Member receiver =
        orgs.members(org).stream()
            .filter(m -> m.active() && m.id().equals(member))
            .findFirst()
            .orElseThrow(() -> new DomainException(404, "接收人员不存在"));
    require(canReceive(graph(org), receiver), 403, "接收人没有有效组卷资格");
    if (member.equals(p.ownerMemberId())) return;
    require(db.transfer(org, paper, revision, member) == 1, 409, "试卷已变化");
    audit(
        org,
        actor,
        "TRANSFER_PAPER",
        paper,
        "previous=" + p.ownerMemberId() + "; receiver=" + member);
  }

  @Transactional(readOnly = true)
  public Page<TransferCandidate> transferCandidates(
      String org, String actor, String paper, String after, int limit) {
    Paper p = owned(org, actor, paper);
    require(after != null && after.length() <= 36 && limit >= 1 && limit <= 100, 400, "分页参数非法");
    var graph = graph(org);
    var rows = orgs.memberPage(org, after, 100);
    var candidates = new ArrayList<TransferCandidate>();
    String cursor = after;
    for (var member : rows) {
      cursor = member.id();
      if (member.active() && !p.ownerMemberId().equals(member.id()) && canReceive(graph, member)) {
        candidates.add(new TransferCandidate(member.id(), member.name()));
        if (candidates.size() == limit) return new Page<>(List.copyOf(candidates), cursor);
      }
    }
    return new Page<>(List.copyOf(candidates), rows.size() == 100 ? cursor : null);
  }

  private boolean canReceive(PermissionGraph graph, Member member) {
    return graph.allowsOperation(member.id(), null, Capability.PAPER_ASSEMBLE)
        && organization.activeAccount(member.accountId());
  }

  public void discard(String org, String actor, String paper, long revision) {
    lock(org);
    Paper p = owned(org, actor, paper);
    require(p.revision() == revision, 409, "试卷已变化");
    require(exams.paperHolds(org, paper) == 0, 409, "试卷快照已被考试持有，不能删除来源试卷");
    require(db.refCount(org, paper) == 0, 409, "已有空间引用，不能按业务草稿删除");
    write(p, p.title(), "DISCARDED", new Structure(List.of(), List.of()), Map.of(), null);
    db.unavailable(org, paper);
    audit(org, actor, "DISCARD_PAPER", paper, "revision=" + revision);
  }

  @Transactional(readOnly = true)
  public QuestionContent referenceAnswer(String org, String actor, String paper, String position) {
    Paper p = owned(org, actor, paper);
    position(p, position);
    Selection s = selections(p).get(position);
    require(s != null, 404, "题位未选题");
    if (s.contentSnapshotId() != null) {
      var saved = bound(org, p, position, s, new HashMap<>());
      return snapshots.content(saved, position);
    }
    Loaded q = load(org, actor, s.spaceId(), s.refId(), s.versionId());
    require(q.head().id().equals(s.questionId()), 404, "题目关联失效");
    var v = questions.version(org, s.questionId(), s.versionId());
    return QuestionContent.combine(q.content(), decode(v.answersJson(), Answers.class));
  }

  @Transactional(readOnly = true)
  public Attachment file(
      String org, String actor, String paper, String position, String file, boolean answer) {
    Paper p = owned(org, actor, paper);
    position(p, position);
    Selection s = selections(p).get(position);
    require(s != null, 404, "题位未选题");
    if (s.contentSnapshotId() != null) {
      var saved = bound(org, p, position, s, new HashMap<>());
      return snapshots.file(saved.row(), position, file, answer);
    }
    Loaded q = load(org, actor, s.spaceId(), s.refId(), s.versionId());
    require(q.head().id().equals(s.questionId()), 404, "题目关联失效");
    require(
        questions.versionLinks(org, s.versionId()).stream()
            .anyMatch(
                l ->
                    l.attachmentId().equals(file)
                        && l.purpose().equals(answer ? "ANSWER" : "BODY")),
        404,
        "附件不属于选定题位");
    Attachment a = questions.attachment(org, file);
    require(a != null && a.fileData() != null, 404, "附件已不可用");
    return a;
  }
}
