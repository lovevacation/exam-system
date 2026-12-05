package com.lazy.examsystem.exam.service;

import static com.lazy.examsystem.common.DomainException.require;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lazy.examsystem.common.*;
import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.exam.domain.AnswerValidator;
import com.lazy.examsystem.exam.domain.AutoScorer;
import com.lazy.examsystem.exam.model.AttemptModel.Answer;
import com.lazy.examsystem.exam.model.WrongQuestion;
import com.lazy.examsystem.exam.persistence.LearningMapper;
import com.lazy.examsystem.exam.persistence.LearningMapper.Run;
import com.lazy.examsystem.exam.selection.QuestionSelection;
import com.lazy.examsystem.exam.selection.QuestionSelection.Candidate;
import com.lazy.examsystem.exam.selection.QuestionSelection.LearningInput;
import com.lazy.examsystem.exam.selection.QuestionSelection.LearningPool;
import com.lazy.examsystem.identity.service.OrganizationAccess;
import com.lazy.examsystem.paper.domain.PaperRules;
import com.lazy.examsystem.paper.model.PaperModel;
import com.lazy.examsystem.paper.model.PaperSnapshotModel;
import com.lazy.examsystem.persistence.OrgMapper;
import com.lazy.examsystem.question.model.QuestionContent;
import com.lazy.examsystem.question.persistence.QuestionCatalog;
import com.lazy.examsystem.question.persistence.QuestionRows;
import com.lazy.examsystem.question.service.QuestionService;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 维护个人练习会话、答题反馈和成绩期限。 */
@Service
@Transactional
public class LearningService {
  public record Pick(String spaceId, String refId, String versionId, BigDecimal maxScore) {}

  public record Source(
      String position, String questionId, String versionId, String spaceId, String refId) {}

  public record Mark(
      String position, String leaf, BigDecimal maxScore, BigDecimal earnedScore, String method) {}

  public record SelfScore(String position, String leaf, BigDecimal earnedScore) {}

  public record View(
      String id,
      String state,
      String mode,
      LocalDateTime startedAt,
      LocalDateTime finishedAt,
      long revision,
      LocalDateTime sessionEnd,
      LocalDateTime scoreEnd,
      List<Source> sources,
      List<Mark> marks,
      BigDecimal maximum,
      BigDecimal partial,
      BigDecimal total,
      boolean detailsAvailable) {}

  public record Session(
      View record,
      Map<String, QuestionContent.PublicContent> questions,
      Map<String, Answer> answers) {}

  private static final class Temporary {
    final String owner;
    final LocalDateTime end;
    final List<PaperSnapshotModel.Item> items;
    // 只保留当前修订和事务正在写入的修订，作答正文仍限当前进程。
    final Map<Long, Map<String, Answer>> answersByRevision = new ConcurrentHashMap<>();

    Temporary(String owner, LocalDateTime end, List<PaperSnapshotModel.Item> items) {
      this.owner = owner;
      this.end = end;
      this.items = List.copyOf(items);
      answersByRevision.put(0L, Map.of());
    }

    Map<String, Answer> answers(Run run) {
      long revision = run.submittedRevision() == null ? run.revision() : run.submittedRevision();
      return answersByRevision.get(revision);
    }

    void save(long previous, Map<String, Answer> changes) {
      long revision = previous + 1;
      var saved = Collections.unmodifiableMap(changes);
      answersByRevision.put(revision, saved);
      TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
        @Override
        public void afterCompletion(int status) {
          if (status == STATUS_COMMITTED) {
            answersByRevision.remove(previous);
          } else {
            // 重试可能已复用同一修订号，只清除本次回滚写入的对象。
            answersByRevision.computeIfPresent(revision, (key, value) -> value == saved ? null : value);
          }
        }
      });
    }
  }

  // 自测题面和进行中的作答限当前进程，已落库的基础成绩按独立期限读取。
  private final Map<String, Temporary> memory = new ConcurrentHashMap<>();
  private final OrganizationAccess access;
  private final OrgMapper orgs;
  private final LearningMapper db;
  private final QuestionService questions;
  private final QuestionCatalog catalog;
  private final ObjectMapper json;
  private final Clock clock;
  private final QuestionSelection selection;
  private final NotebookQuestionSources notebook;

  public LearningService(
      OrganizationAccess access,
      OrgMapper orgs,
      LearningMapper db,
      QuestionService questions,
      QuestionCatalog catalog,
      ObjectMapper json,
      Clock clock, QuestionSelection selection, NotebookQuestionSources notebook) {
    this.access = access;
    this.orgs = orgs;
    this.db = db;
    this.questions = questions;
    this.catalog = catalog;
    this.json = json;
    this.clock = clock;
    this.selection = selection;
    this.notebook = notebook;
  }

  private LocalDateTime now() {
    return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
  }

  private String encode(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (java.io.IOException ex) {
      throw new IllegalStateException(ex);
    }
  }

  private <T> T decode(String value, TypeReference<T> type) {
    try {
      return json.readValue(value, type);
    } catch (java.io.IOException ex) {
      throw new IllegalStateException(ex);
    }
  }

  private Run own(String org, String actor, String id) {
    require(orgs.lock(org) != null, 404, "机构不存在");
    var r = db.own(org, access.member(org, actor).id(), id);
    require(r != null, 404, "没有此学习记录");
    return r;
  }

  private List<Source> sources(Run r) {
    return decode(r.sourcesJson(), new TypeReference<>() {});
  }

  private Temporary live(Run r) {
    require(now().isBefore(r.sessionEnd()), 410, "自测临时材料已到期");
    var t = memory.get(r.id());
    require(t != null, 410, "会话中断，请重新开始");
    return t;
  }

  private void checkSource(String org, String actor, Source s) {
    var v = questions.read(org, actor, s.spaceId(), s.refId(), s.versionId(), false);
    require(v.questionId().equals(s.questionId()), 404, "来源不匹配");
  }

  public Session start(String org, String actor, List<Pick> picks) {
    return start(org, actor, picks, null, null, null, null);
  }

  public Session start(String org, String actor, List<Pick> picks, List<String> wrongIds,
      String strategy, Integer questionCount, Integer wrongPercent) {
    return create(org, actor,
        () -> select(org, actor, picks, wrongIds, strategy, questionCount, wrongPercent, false), "SELF_TEST");
  }

  public QuestionSelection.Options selectionStrategies(String org, String actor) {
    access.member(org, actor);
    return selection.options();
  }

  Session retry(String org, String actor, String record, String strategy) {
    String id = strategy == null ? QuestionSelection.ORIGINAL_VERSION : strategy;
    return create(org, actor, () -> {
      var picks = select(org, actor, null, List.of(record), id, null, null, true);
      require(picks != null && picks.size() == 1, 422, "单题重练策略须返回一道题");
      return picks;
    }, "PRACTICE");
  }

  private List<Pick> select(String org, String actor, List<Pick> manual, List<String> wrongIds,
      String id, Integer questionCount, Integer wrongPercent, boolean singleRetry) {
    var strategy = selection.learning(id);
    var pool = strategy.pool();
    require(!singleRetry || pool == LearningPool.WRONG_QUESTIONS, 400, "请选择支持单题重练的选题策略");
    boolean hasManual = manual != null && !manual.isEmpty();
    boolean hasWrong = wrongIds != null && !wrongIds.isEmpty();
    require((manual == null || manual.size() <= 50) && (wrongIds == null || wrongIds.size() <= 50),
        400, "每类候选题最多可选 50 道");
    require(!(pool == LearningPool.MANUAL && hasWrong) && !(pool == LearningPool.WRONG_QUESTIONS && hasManual),
        400, "候选题来源与选题策略不匹配");
    require(pool == LearningPool.MIXED || (questionCount == null && wrongPercent == null),
        400, "题量和错题比例仅用于混合选题");
    var candidates = hasManual ? manual.stream().map(pick -> {
      var version = activePick(org, actor, pick);
      return new Candidate(version.questionId(), pick);
    }).toList() : List.<Candidate>of();
    var wrong = hasWrong ? wrongIds.stream().distinct().map(record -> notebook.candidate(org, actor, record)).toList()
        : List.<Candidate>of();
    return strategy.select(new LearningInput(org, actor, candidates, wrong, questionCount, wrongPercent));
  }

  private QuestionService.VersionView activePick(String org, String actor, Pick pick) {
    require(pick != null && pick.versionId() != null && !pick.versionId().isBlank(), 400, "请选择明确题目版本");
    var version = questions.read(org, actor, pick.spaceId(), pick.refId(), pick.versionId(), false);
    require(version.state().equals("ACTIVE"), 409, "停用题目不能用于新练习或自测");
    return version;
  }

  public Session practice(String org, String actor, Pick pick) {
    return create(org, actor, () -> Collections.singletonList(pick), "PRACTICE");
  }

  /** 冻结源题版本与分值，完整作答保留在有界的临时会话中。 */
  private Session create(String org, String actor, Supplier<List<Pick>> choose, String mode) {
    require(orgs.lock(org) != null, 404, "机构不存在");
    var member = access.requireCapability(org, actor, null, Capability.SELF_LEARN);
    var policy = db.policy(org);
    require(policy != null, 409, "机构尚未配置自测期限");
    var picks = choose.get();
    require(picks != null && !picks.isEmpty() && picks.size() <= 50, 400, "每次自测须选择1至50题");
    var start = now();
    var end = start.plusSeconds(policy.sessionSeconds());
    require(db.recent(org, member.id(), start.minusMinutes(1)) < 12, 429, "创建过于频繁");
    List<Source> sources = new ArrayList<>();
    List<PaperSnapshotModel.Item> items = new ArrayList<>();
    Set<String> unique = new HashSet<>();
    for (var pick : picks) {
      var view = activePick(org, actor, pick);
      require(unique.add(view.questionId()), 400, "题目重复");
      String pos = Integer.toString(items.size() + 1);
      var points =
          PaperRules.grading(
              new PaperModel.Group(
                  pos,
                  view.content().type(),
                  1,
                  PaperRules.score(pick.maxScore()),
                  null,
                  null,
                  null,
                  null),
              view.content());
      var selection =
          new PaperModel.Selection(
              view.questionId(),
              view.versionId(),
              pick.spaceId(),
              pick.refId(),
              PaperModel.Origin.MANUAL,
              true,
              null,
              points);
      items.add(new PaperSnapshotModel.Item(pos, selection, view.content(), false));
      sources.add(
          new Source(pos, view.questionId(), view.versionId(), pick.spaceId(), pick.refId()));
    }
    require(
        encode(items).getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 262144,
        413,
        "自测卷面过大");
    String id = UUID.randomUUID().toString();
    var run =
        new Run(
            id,
            org,
            member.id(),
            start,
            end,
            start.plusSeconds(policy.scoreSeconds()),
            encode(sources),
            null,
            0,
            mode,
            null);
    db.insert(run);
    db.countCreation(run);
    synchronized (memory) {
      memory.values().removeIf(t -> !start.isBefore(t.end));
      require(
          memory.size() < 256
              && memory.values().stream().filter(t -> t.owner.equals(member.id())).count() < 4,
          429,
          "临时会话容量已满");
      memory.put(id, new Temporary(member.id(), end, items));
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          public void afterCompletion(int status) {
            if (status != STATUS_COMMITTED) memory.remove(id);
          }
        });
    return session(run, actor);
  }

  private View view(Run r) {
    var now = now();
    var temp = memory.get(r.id());
    boolean live = temp != null && now.isBefore(r.sessionEnd());
    String score = now.isBefore(r.scoreEnd()) ? db.items(r.id(), now) : null;
    List<Mark> marks = score == null ? List.of() : decode(score, new TypeReference<>() {});
    var max = marks.stream().map(Mark::maxScore).reduce(BigDecimal.ZERO, BigDecimal::add);
    var partial =
        marks.stream()
            .map(Mark::earnedScore)
            .filter(Objects::nonNull)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    boolean complete = !marks.isEmpty() && marks.stream().allMatch(i -> i.earnedScore() != null);
    String state =
        !now.isBefore(r.scoreEnd())
            ? "EXPIRED"
            : r.submittedRevision() != null
                ? "SUBMITTED"
                : !now.isBefore(r.sessionEnd()) ? "EXPIRED" : live ? "ACTIVE" : "INTERRUPTED";
    return new View(
        r.id(),
        state,
        r.mode(),
        r.startedAt(),
        r.finishedAt(),
        r.revision(),
        r.sessionEnd(),
        r.scoreEnd(),
        sources(r),
        marks,
        score == null ? null : max,
        score == null ? null : partial,
        complete ? partial : null,
        live);
  }

  private Session session(Run r, String actor) {
    var temp = live(r);
    Map<String, QuestionContent.PublicContent> visible = new LinkedHashMap<>();
    for (var source : sources(r)) checkSource(r.orgId(), actor, source);
    temp.items.forEach(i -> visible.put(i.position(), i.content()));
    return new Session(view(r), visible, temp.answers(r));
  }

  public Session session(String org, String actor, String id) {
    return session(own(org, actor, id), actor);
  }

  public View save(
      String org, String actor, String id, long revision, Map<String, Answer> changes) {
    var r = own(org, actor, id);
    var temp = live(r);
    require(r.submittedRevision() == null && revision == r.revision(), 409, "会话状态或修订已变化");
    require(changes != null && changes.size() <= temp.items.size(), 400, "作答题位无效");
    var next = new HashMap<>(temp.answers(r));
    for (var entry : changes.entrySet()) {
      var item =
          temp.items.stream()
              .filter(i -> i.position().equals(entry.getKey()))
              .findFirst()
              .orElseThrow(() -> new DomainException(400, "题位无效"));
      AnswerValidator.validate(item.content(), entry.getValue());
      if (entry.getValue() == null) next.remove(entry.getKey());
      else next.put(entry.getKey(), entry.getValue());
    }
    require(
        encode(next).getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 65536,
        413,
        "作答超限");
    require(db.advance(id, revision) == 1, 409, "作答修订已变化");
    temp.save(revision, next);
    return view(db.own(org, r.ownerId(), id));
  }

  /** 按作答修订幂等提交，重新核验来源并持久化基础成绩。 */
  public View submit(String org, String actor, String id, long revision) {
    var r = own(org, actor, id);
    if (r.submittedRevision() != null) {
      require(revision == r.submittedRevision(), 409, "提交版本不一致");
      return view(r);
    }
    var temp = live(r);
    require(revision == r.revision(), 409, "作答修订已变化");
    List<Mark> marks = new ArrayList<>();
    for (var item : temp.items) {
      var s = item.source();
      if (!questions.canReadVersion(org, actor, s.spaceId(), s.refId(), s.versionId())) {
        s.gradingPoints()
            .forEach(
                (leaf, max) ->
                    marks.add(new Mark(item.position(), leaf, max, null, "UNAVAILABLE")));
        continue;
      }
      var version = catalog.version(org, s.questionId(), s.versionId());
      QuestionContent.Answers answers = decode(version.answersJson(), new TypeReference<>() {});
      var full = QuestionContent.combine(item.content(), answers);
      for (var mark : AutoScorer.score(item, full, temp.answers(r).get(item.position()), false)) {
        marks.add(
            new Mark(
                item.position(),
                mark.leafKey(),
                mark.maxScore(),
                mark.earnedScore(),
                mark.earnedScore() == null ? "PENDING" : "AUTO"));
      }
    }
    require(now().isBefore(r.sessionEnd()) && db.submit(id, revision, now()) == 1, 409, "会话已结束");
    db.score(id, r.scoreEnd(), encode(marks));
    return view(db.own(org, r.ownerId(), id));
  }

  public View selfScore(String org, String actor, String id, long revision, List<SelfScore> input) {
    var r = own(org, actor, id);
    live(r);
    require(r.submittedRevision() != null && r.revision() == revision, 409, "成绩修订已变化");
    var marks = new ArrayList<>(view(r).marks());
    require(input != null && !input.isEmpty() && input.size() <= marks.size(), 400, "自评项无效");
    for (var score : input) {
      require(score != null, 400, "缺少自评项");
      int index = -1;
      for (int i = 0; i < marks.size(); i++) {
        var m = marks.get(i);
        if (m.position().equals(score.position()) && m.leaf().equals(score.leaf())) {
          index = i;
          break;
        }
      }
      require(index >= 0, 400, "不是本次自测的题项");
      var m = marks.get(index);
      require(
          m.method().equals("PENDING")
              && PaperRules.score(score.earnedScore()).compareTo(m.maxScore()) <= 0,
          400,
          "题项不可自评或超过满分");
      checkSource(
          org,
          actor,
          sources(r).stream()
              .filter(s -> s.position().equals(m.position()))
              .findFirst()
              .orElseThrow());
      marks.set(index, new Mark(m.position(), m.leaf(), m.maxScore(), score.earnedScore(), "SELF"));
    }
    require(
        db.update(id, encode(marks), now()) == 1 && db.advance(id, revision) == 1, 409, "成绩已变化");
    return view(db.own(org, r.ownerId(), id));
  }

  // 反馈须在有效会话内访问，且当前成员仍可读取原题来源。
  public QuestionContent.Answers feedback(String org, String actor, String id, String position) {
    var r = own(org, actor, id);
    live(r);
    require(r.submittedRevision() != null, 409, "须先提交");
    var s = source(r, position);
    checkSource(org, actor, s);
    var v = catalog.version(org, s.questionId(), s.versionId());
    return decode(v.answersJson(), new TypeReference<QuestionContent.Answers>() {});
  }

  public QuestionRows.Attachment feedbackFile(
      String org, String actor, String id, String position, String file) {
    var r = own(org, actor, id);
    live(r);
    require(r.submittedRevision() != null, 409, "须先提交");
    var s = source(r, position);
    checkSource(org, actor, s);
    require(
        catalog.versionLinks(org, s.versionId()).stream()
            .anyMatch(l -> file.equals(l.attachmentId()) && "ANSWER".equals(l.purpose())),
        404,
        "附件不存在");
    var attachment = catalog.attachment(org, file);
    require(attachment != null && attachment.fileData() != null, 404, "附件已过期");
    return attachment;
  }

  WrongQuestion.Captured wrongQuestion(String org, String actor, String id, String position) {
    var run = own(org, actor, id);
    require(run.submittedRevision() != null, 409, "须先提交练习");
    var source = source(run, position);
    var score = WrongQuestion.scoredWrong(view(run).marks().stream()
        .filter(mark -> mark.position().equals(position))
        .map(mark -> new WrongQuestion.Score(mark.earnedScore(), mark.maxScore()))
        .toList());
    var temporary = memory.get(id);
    var answers = temporary != null && now().isBefore(run.sessionEnd()) ? temporary.answers(run) : null;
    return new WrongQuestion.Captured(id, score, answers != null, answers == null ? null : answers.get(position),
        new WrongQuestion.QuestionRef(source.questionId(), source.versionId(), source.spaceId(), source.refId(), true));
  }

  private Source source(Run r, String pos) {
    return sources(r).stream()
        .filter(s -> s.position().equals(pos))
        .findFirst()
        .orElseThrow(() -> new DomainException(404, "题位不存在"));
  }

  public QuestionService.VersionView source(
      String org, String actor, String id, String pos, String space, String ref) {
    var s = source(own(org, actor, id), pos);
    require((space == null) == (ref == null), 400, "须同时指定来源空间及引用");
    var v =
        questions.read(
            org,
            actor,
            space == null ? s.spaceId() : space,
            ref == null ? s.refId() : ref,
            s.versionId(),
            false);
    require(v.questionId().equals(s.questionId()), 404, "来源不匹配");
    return v;
  }

  public View record(String org, String actor, String id) {
    return view(own(org, actor, id));
  }

  public List<View> list(String org, String actor, String after, int limit) {
    require(limit > 0 && limit <= 100 && after.length() <= 36, 400, "分页参数无效");
    return db.page(org, access.member(org, actor).id(), after, limit).stream()
        .map(this::view)
        .toList();
  }

  public void delete(String org, String actor, String id) {
    var r = own(org, actor, id);
    db.delete(org, r.ownerId(), id);
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          public void afterCommit() {
            memory.remove(id);
          }
        });
  }

  @Scheduled(fixedDelayString = "${exam.learning.cleanup-ms:60000}")
  public void purge() {
    var now = now();
    memory.values().removeIf(t -> !now.isBefore(t.end));
    db.purge(now);
    db.purgeCreations(now.minusMinutes(1));
  }
}
