package com.lazy.examsystem.exam.service;

import static com.lazy.examsystem.common.DomainException.require;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.lazy.examsystem.common.DomainException;
import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.common.permission.PeopleSelector;
import com.lazy.examsystem.common.permission.PeopleSelector.Coordinate;
import com.lazy.examsystem.exam.domain.AnswerValidator;
import com.lazy.examsystem.exam.domain.AutoScorer;
import com.lazy.examsystem.exam.model.AttemptModel.*;
import com.lazy.examsystem.exam.model.ExamModel.ContextChoice;
import com.lazy.examsystem.exam.model.ExamModel.CoordinateChoice;
import com.lazy.examsystem.exam.model.ExamModel.Page;
import com.lazy.examsystem.exam.model.ExamModel.SnapshotChoice;
import com.lazy.examsystem.exam.model.WrongQuestion;
import com.lazy.examsystem.exam.persistence.ClassroomQuizMapper;
import com.lazy.examsystem.exam.persistence.ClassroomQuizMapper.*;
import com.lazy.examsystem.exam.selection.QuestionSelection;
import com.lazy.examsystem.identity.service.OrganizationAccess;
import com.lazy.examsystem.paper.model.PaperSnapshotModel;
import com.lazy.examsystem.paper.service.PaperSnapshotStore;
import com.lazy.examsystem.persistence.OrgMapper;
import com.lazy.examsystem.persistence.SpaceMapper;
import com.lazy.examsystem.question.model.QuestionContent;
import com.lazy.examsystem.question.model.QuestionContent.Type;
import com.lazy.examsystem.question.persistence.QuestionRows.Attachment;
import com.lazy.examsystem.question.service.QuestionService;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 冻结小测名单，并以每名学生的分派记录为单位协调开始、保存、交卷和延期。 */
@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class ClassroomQuizService {
  private static final Capability ASSIGN = Capability.QUIZ_ASSIGN;
  private static final Set<Type> OBJECTIVE = Set.of(Type.SINGLE, Type.MULTIPLE, Type.BOOLEAN);
  private final ClassroomQuizMapper db;
  private final OrganizationAccess access;
  private final OrgMapper orgs;
  private final ExamService exams;
  private final PaperSnapshotStore snapshots;
  private final SpaceMapper resources;
  private final ObjectMapper json;
  private final Clock clock;
  private final QuestionSelection selection;

  public record Publish(
      @NotBlank @Size(max = 36) String contextId,
      @NotBlank @Size(max = 36) String snapshotId,
      @NotBlank @Size(max = 200) String title,
      @NotNull LocalDateTime opensAt,
      @NotNull LocalDateTime closesAt,
      @Min(1) @Max(1440) int durationMinutes,
      @Min(1) @Max(50) int questionCount,
      @Min(1) @Max(10) int maxAttempts,
      boolean redraw,
      @NotEmpty @Size(max = 100) List<Coordinate> selectors,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Size(max = 40) String selectionStrategy) {
    public Publish {
      // 缺省和显式默认产生同一请求摘要，兼容已保存的小测发布回执。
      if (QuestionSelection.UNIFORM_RANDOM.equals(selectionStrategy)) selectionStrategy = null;
    }

    public Publish(String contextId, String snapshotId, String title, LocalDateTime opensAt,
        LocalDateTime closesAt, int durationMinutes, int questionCount, int maxAttempts,
        boolean redraw, List<Coordinate> selectors) {
      this(contextId, snapshotId, title, opensAt, closesAt, durationMinutes, questionCount,
          maxAttempts, redraw, selectors, null);
    }
  }

  public record RunSummary(
      String id,
      int number,
      String state,
      LocalDateTime deadlineAt,
      LocalDateTime submittedAt,
      BigDecimal score) {}

  public record StudentQuiz(
      String id,
      String title,
      LocalDateTime opensAt,
      LocalDateTime closesAt,
      int durationMinutes,
      int questionCount,
      int maxAttempts,
      List<RunSummary> attempts) {}

  public record Participant(
      String memberId,
      String name,
      LocalDateTime closesAt,
      long revision,
      List<RunSummary> attempts) {}

  private record Student(Quiz quiz, Assignment assignment) {}

  private record Selected(
      PaperSnapshotModel.View snapshot, Map<String, PaperSnapshotModel.Item> items) {}

  public ClassroomQuizService(
      ClassroomQuizMapper db,
      OrganizationAccess access,
      OrgMapper orgs,
      ExamService exams,
      PaperSnapshotStore snapshots,
      SpaceMapper resources,
      ObjectMapper json,
      Clock clock, QuestionSelection selection) {
    this.db = db;
    this.access = access;
    this.orgs = orgs;
    this.exams = exams;
    this.snapshots = snapshots;
    this.resources = resources;
    this.json = json.copy().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
    this.clock = clock;
    this.selection = selection;
  }

  private static String id() {
    return UUID.randomUUID().toString();
  }

  private LocalDateTime now() {
    return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
  }

  private static LocalDateTime earlier(LocalDateTime a, LocalDateTime b) {
    return a.isBefore(b) ? a : b;
  }

  private static void page(String after, int limit) {
    require(after.length() <= 36 && limit >= 1 && limit <= 100, 400, "分页参数不合法");
  }

  private static <T> Page<T> paged(List<T> rows, int limit, String last) {
    return new Page<>(rows, rows.size() == limit ? last : null);
  }

  private String encode(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (Exception error) {
      throw new IllegalStateException(error);
    }
  }

  private <T> T decode(String value, TypeReference<T> type) {
    try {
      return json.readValue(value, type);
    } catch (Exception error) {
      throw new IllegalStateException("小测记录无法读取", error);
    }
  }

  public List<ContextChoice> contexts(String org, String actor) {
    return exams.contexts(org, actor, ASSIGN);
  }

  public Page<CoordinateChoice> coordinates(
      String org, String actor, String context, String after, int limit) {
    return exams.coordinateChoices(org, actor, context, after, limit, ASSIGN);
  }

  public Page<SnapshotChoice> snapshots(
      String org, String actor, String context, String after, int limit) {
    return exams.snapshotChoices(org, actor, context, after, limit, ASSIGN);
  }

  public Quiz publish(String org, String actor, Publish in, String key) {
    require(orgs.lock(org) != null, 404, "机构不存在");
    var owner = access.requireCapability(org, actor, in.contextId(), ASSIGN);
    require(key != null && !key.isBlank() && key.length() <= 100, 400, "请提供有效的发布请求键");
    String hash = QuestionService.hash(encode(in).getBytes(StandardCharsets.UTF_8));
    // 发布回执与名单同事务保存，网络重试可找回原活动。
    var receipt = db.receipt(org, actor, key);
    if (receipt != null) {
      require(hash.equals(receipt.requestHash()), 409, "同一发布请求键的内容不同");
      return managed(org, actor, receipt.quizId());
    }
    var strategy = selection.quiz(in.selectionStrategy());
    LocalDateTime opens = in.opensAt().withNano(0), closes = in.closesAt().withNano(0);
    require(opens.isBefore(closes) && now().isBefore(closes), 400, "小测开放时间不合法");
    var frozen = exams.selectableSnapshot(org, owner.id(), in.snapshotId(), true);
    var source = snapshots.publicView(org, frozen.id());
    require(
        source.body().items().stream().filter(i -> OBJECTIVE.contains(i.content().type())).count()
            >= in.questionCount(),
        409,
        "快照中可抽取的单选、多选和判断题数量不足");
    // 发布时解析身份坐标并冻结名单。学生作答时只核对有效成员与分派。
    var people =
        PeopleSelector.resolve(
            access.graph(org),
            in.contextId(),
            in.selectors(),
            orgs.members(org).stream().filter(m -> access.activeAccount(m.accountId())).toList(),
            1000);
    require(!people.isEmpty(), 422, "小测名单不能为空");
    var quiz =
        new Quiz(
            id(),
            org,
            in.contextId(),
            owner.id(),
            frozen.id(),
            in.title(),
            opens,
            closes,
            in.durationMinutes(),
            in.questionCount(),
            in.maxAttempts(),
            in.redraw(),
            strategy.id());
    db.insert(quiz);
    for (var person : people)
      db.assign(new Assignment(id(), org, quiz.id(), person.memberId(), person.name(), closes, 0));
    db.recordReceipt(org, actor, key, hash, quiz.id());
    orgs.audit(
        id(), org, actor, "PUBLISH_CLASSROOM_QUIZ", quiz.id(), "participants=" + people.size());
    return quiz;
  }

  public Page<Quiz> assigned(String org, String actor, String after, int limit) {
    page(after, limit);
    var member = access.member(org, actor);
    var rows = db.assigned(org, member.id(), after, limit);
    var graph = access.graph(org, member.id());
    var visible =
        rows.stream()
            .filter(q -> graph.allowsOperation(member.id(), q.contextId(), ASSIGN))
            .toList();
    // 游标按数据库扫描结果推进，即使过滤权限后本页为空也能继续翻页。
    return new Page<>(visible, rows.size() == limit ? rows.getLast().id() : null);
  }

  public Page<StudentQuiz> mine(String org, String actor, String after, int limit) {
    page(after, limit);
    var member = access.member(org, actor);
    var rows = db.mine(org, member.id(), after, limit);
    var views =
        rows.stream()
            .map(
                q -> {
                  var assignment = db.enrollment(org, q.id(), member.id());
                  return new StudentQuiz(
                      q.id(),
                      q.title(),
                      q.opensAt(),
                      assignment.closesAt(),
                      q.durationMinutes(),
                      q.questionCount(),
                      q.maxAttempts(),
                      summaries(assignment));
                })
            .toList();
    return paged(views, limit, rows.isEmpty() ? null : rows.getLast().id());
  }

  private Quiz quiz(String org, String quiz) {
    var q = db.quiz(org, quiz);
    require(q != null, 404, "小测不可访问");
    return q;
  }

  private Quiz managed(String org, String actor, String quiz) {
    var q = quiz(org, quiz);
    var member = access.requireCapability(org, actor, q.contextId(), ASSIGN);
    require(member.id().equals(q.ownerMemberId()), 404, "小测不可管理");
    return q;
  }

  private Student assignedStudent(String org, String quizId, String member) {
    var q = quiz(org, quizId);
    // 同一学生在同一小测的开始、保存、交卷和延期共享这把分派行锁。
    var assignment = db.lockEnrollment(org, quizId, member);
    require(assignment != null, 404, "没有本人的小测分派");
    return new Student(q, assignment);
  }

  private Student student(String org, String actor, String quizId) {
    require(orgs.share(org) != null, 404, "机构不存在");
    return assignedStudent(org, quizId, access.member(org, actor).id());
  }

  private List<RunSummary> summaries(Assignment assignment) {
    return db.runs(assignment.orgId(), assignment.id()).stream()
        .map(
            run ->
                new RunSummary(
                    run.id(),
                    run.attemptNo(),
                    run.state(),
                    run.deadlineAt(),
                    run.submittedAt(),
                    run.score()))
        .toList();
  }

  public Page<Participant> roster(String org, String actor, String quiz, String after, int limit) {
    page(after, limit);
    managed(org, actor, quiz);
    var rows = db.roster(org, quiz, after, limit);
    return paged(
        rows.stream().map(this::participant).toList(),
        limit,
        rows.isEmpty() ? null : rows.getLast().id());
  }

  private Participant participant(Assignment a) {
    return new Participant(a.memberId(), a.memberName(), a.closesAt(), a.revision(), summaries(a));
  }

  public Participant extend(
      String org,
      String actor,
      String quiz,
      String member,
      long revision,
      LocalDateTime requested,
      String reason) {
    require(orgs.share(org) != null, 404, "机构不存在");
    var q = managed(org, actor, quiz);
    var a = db.lockEnrollment(org, quiz, member);
    require(a != null, 404, "小测分派不存在");
    LocalDateTime now = now(), closes = requested.withNano(0);
    require(now.isBefore(a.closesAt()) && closes.isAfter(a.closesAt()), 409, "只可延长尚未关闭的小测");
    require(db.extend(a.id(), revision, closes) == 1, 409, "小测分派已变化");
    var runs = db.runs(org, a.id());
    if (!runs.isEmpty()) {
      // 按原答卷时限结算。已经超时的尝试保持封卷，延期可用于后续尝试。
      var run = settle(new Student(q, a), runs.getFirst(), now);
      if (run.state().equals("IN_PROGRESS"))
        db.extendRun(run.id(), earlier(run.startedAt().plusMinutes(q.durationMinutes()), closes));
    }
    orgs.audit(
        id(), org, actor, "EXTEND_CLASSROOM_QUIZ", quiz, member + " " + closes + " " + reason);
    return participant(db.enrollment(org, quiz, member));
  }

  private PaperSnapshotModel.View source(Quiz q) {
    var resource = resources.resource(q.orgId(), q.snapshotId());
    require(
        resource != null && resource.available() && resource.type().equals("SNAPSHOT"),
        404,
        "小测卷面不可用");
    return snapshots.publicView(q.orgId(), q.snapshotId());
  }

  private Selected selected(Quiz q, Run run) {
    var source = source(q);
    // 答卷保存抽取的题位顺序，恢复和自动结算复用同一份冻结快照。
    var pos = decode(run.positionsJson(), new TypeReference<List<String>>() {});
    var byPosition = new HashMap<String, PaperSnapshotModel.Item>();
    source.body().items().forEach(i -> byPosition.put(i.position(), i));
    var items = new LinkedHashMap<String, PaperSnapshotModel.Item>();
    for (String key : pos) {
      var item = byPosition.get(key);
      require(item != null && OBJECTIVE.contains(item.content().type()), 409, "小测题位不可用");
      items.put(key, item);
    }
    require(items.size() == q.questionCount(), 409, "小测题量不一致");
    return new Selected(source, items);
  }

  private Map<String, Answer> answers(Run run) {
    return new TreeMap<>(decode(run.answersJson(), new TypeReference<Map<String, Answer>>() {}));
  }

  private View view(Quiz q, Run r) {
    boolean live = r.state().equals("IN_PROGRESS");
    return new View(
        r.id(),
        q.snapshotId(),
        r.startedAt(),
        r.deadlineAt(),
        r.submittedAt(),
        r.state(),
        r.revision(),
        live ? answers(r) : Map.of(),
        live);
  }

  private Session session(Student student, Run run) {
    var quiz = student.quiz();
    return new Session(
        quiz.id(),
        student.assignment().id(),
        "PUBLISHED",
        run.state(),
        now(),
        view(quiz, run),
        null);
  }

  public Session start(String org, String actor, String quiz, String previous) {
    var s = student(org, actor, quiz);
    var q = s.quiz();
    var a = s.assignment();
    var runs = db.runs(org, a.id());
    LocalDateTime now = now();
    Run latest = runs.isEmpty() ? null : settle(s, runs.getFirst(), now);
    // 显式提交最新已结束答卷的 ID 才能开启下一次，重复请求恢复同一份答卷。
    if (latest != null && (latest.state().equals("IN_PROGRESS") || !latest.id().equals(previous)))
      return session(s, latest);
    require(latest != null || previous == null, 409, "小测作答已变化");
    require(!now.isBefore(q.opensAt()) && now.isBefore(a.closesAt()), 409, "小测当前不开放");
    require(runs.size() < q.maxAttempts(), 409, "小测机会已用完");
    String positions;
    if (latest != null && !q.redraw()) positions = latest.positionsJson();
    else {
      var available = source(q).body().items().stream()
          .filter(item -> OBJECTIVE.contains(item.content().type())).toList();
      require(available.size() >= q.questionCount(), 409, "小测题量不足");
      var chosen = selection.quiz(q.selectionStrategy()).select(available, q.questionCount());
      var allowed = new HashSet<>(available.stream().map(PaperSnapshotModel.Item::position).toList());
      require(chosen != null && chosen.size() == q.questionCount() && new HashSet<>(chosen).size() == chosen.size()
          && allowed.containsAll(chosen), 422, "选题策略返回了无效的小测题位");
      positions = encode(chosen);
    }
    now = now();
    require(now.isBefore(a.closesAt()), 409, "小测当前不开放");
    var start = now.withNano(0);
    var deadline = earlier(start.plusMinutes(q.durationMinutes()), a.closesAt());
    var run =
        new Run(
            id(),
            org,
            quiz,
            a.id(),
            runs.size() + 1,
            start,
            deadline,
            null,
            "IN_PROGRESS",
            0,
            null,
            null,
            positions,
            "{}",
            null);
    db.open(run);
    return session(s, run);
  }

  private Run run(Student s, String attemptId) {
    var run = db.run(s.quiz().orgId(), s.assignment().id(), attemptId);
    require(run != null, 404, "小测答卷不可访问");
    return run;
  }

  private Run seal(
      Student s,
      Run run,
      Selected selected,
      Map<String, Answer> answers,
      String state,
      LocalDateTime when,
      String hash) {
    var keys = snapshots.answerKey(s.quiz().orgId(), s.quiz().snapshotId());
    long correct = 0;
    for (var item : selected.items().values()) {
      var key = keys.get(item.position());
      require(key != null, 409, "小测评分标准不可用");
      if (AutoScorer.isCorrectChoice(
          QuestionContent.combine(item.content(), key), answers.get(item.position()))) correct++;
    }
    // 自动判分期间若已越过答卷截止，只用此前保存的答案结算。
    if (state.equals("SUBMITTED") && !now().isBefore(run.deadlineAt()))
      return seal(s, run, selected, answers(run), "AUTO_SUBMITTED", run.deadlineAt(), null);
    require(
        db.seal(
                run.id(),
                run.revision(),
                encode(answers),
                state,
                when,
                BigDecimal.valueOf(correct),
                hash)
            == 1,
        409,
        "小测答卷已变化");
    return run(s, run.id());
  }

  private Run settle(Student s, Run run, LocalDateTime time) {
    if (!run.state().equals("IN_PROGRESS") || time.isBefore(run.deadlineAt())) return run;
    return seal(
        s, run, selected(s.quiz(), run), answers(run), "AUTO_SUBMITTED", run.deadlineAt(), null);
  }

  public record QuizMistake(String position, int number) {}

  private record WrongItem(QuizMistake item, WrongQuestion.Captured captured) {}

  public List<QuizMistake> wrongItems(String org, String actor, String quiz, String attempt) {
    return quizWrongItems(org, actor, quiz, attempt).stream().map(WrongItem::item).toList();
  }

  WrongQuestion.Captured wrongQuestion(String org, String actor, String quiz, String attempt, String position) {
    return quizWrongItems(org, actor, quiz, attempt).stream()
        .filter(item -> item.item().position().equals(position)).findFirst()
        .orElseThrow(() -> new DomainException(409, "此题尚无已确认的失分")).captured();
  }

  private List<WrongItem> quizWrongItems(String org, String actor, String quiz, String attempt) {
    // 等待全部个人期限关闭，确保逐题结果不会成为正在进行的小测的答案提示。
    require(orgs.lock(org) != null, 404, "机构不存在");
    var student = assignedStudent(org, quiz, access.member(org, actor).id());
    var run = run(student, attempt);
    var now = now();
    require(!now.isBefore(db.lastClose(org, quiz)), 409, "本场小测结束后可查看错题");
    run = settle(student, run, now);
    var selected = selected(student.quiz(), run);
    var answers = answers(run);
    var keys = snapshots.answerKey(org, selected.snapshot().id());
    var mistakes = new ArrayList<WrongItem>();
    int number = 0;
    for (var item : selected.items().values()) {
      number++;
      var key = keys.get(item.position());
      require(key != null, 409, "小测评分标准不可用");
      var answer = answers.get(item.position());
      if (!AutoScorer.isCorrectChoice(QuestionContent.combine(item.content(), key), answer)) {
        var captured = new WrongQuestion.Captured(attempt,
            new WrongQuestion.Score(BigDecimal.ZERO, BigDecimal.ONE), true, answer, WrongQuestion.QuestionRef.from(item));
        mistakes.add(new WrongItem(new QuizMistake(item.position(), number), captured));
      }
    }
    return mistakes;
  }

  public Session current(String org, String actor, String quiz, String attempt) {
    var s = student(org, actor, quiz);
    return session(s, settle(s, run(s, attempt), now()));
  }

  @Transactional(
      isolation = Isolation.READ_COMMITTED,
      noRollbackFor = AttemptService.ClosedAttempt.class)
  public Paper paper(String org, String actor, String quiz, String attempt) {
    var s = student(org, actor, quiz);
    var run = settle(s, run(s, attempt), now());
    if (!run.state().equals("IN_PROGRESS")) throw new AttemptService.ClosedAttempt();
    var items =
        selected(s.quiz(), run).items().values().stream()
            .map(i -> new Item(i.position(), Map.of("item", BigDecimal.ONE), i.content()))
            .toList();
    return new Paper(
        s.quiz().snapshotId(),
        s.quiz().title(),
        BigDecimal.valueOf(items.size()),
        List.of(),
        items);
  }

  @Transactional(
      isolation = Isolation.READ_COMMITTED,
      noRollbackFor = AttemptService.ClosedAttempt.class)
  public Attachment file(
      String org, String actor, String quiz, String attempt, String position, String file) {
    var s = student(org, actor, quiz);
    var run = settle(s, run(s, attempt), now());
    if (!run.state().equals("IN_PROGRESS")) throw new AttemptService.ClosedAttempt();
    var selected = selected(s.quiz(), run);
    require(selected.items().containsKey(position), 404, "附件题位不属于本次小测");
    return snapshots.bodyFile(org, selected.snapshot(), position, file);
  }

  public Outcome write(
      String org,
      String actor,
      String quiz,
      String attempt,
      long revision,
      Map<String, Answer> changes,
      boolean submit) {
    var s = student(org, actor, quiz);
    var r = settle(s, run(s, attempt), now());
    require(changes.size() <= 50, 400, "小测作答题量超过上限");
    String hash =
        submit ? QuestionService.hash(encode(changes).getBytes(StandardCharsets.UTF_8)) : null;
    // 手动交卷只接受原提交版本和内容完全一致的重放。
    if (submit && r.state().equals("SUBMITTED")) {
      require(
          Objects.equals(r.submittedFromRevision(), revision)
              && Objects.equals(r.submissionHash(), hash),
          409,
          "与已提交的小测答卷不同");
      return new Outcome(true, "SUBMITTED", now(), view(s.quiz(), r));
    }
    if (r.state().equals("AUTO_SUBMITTED"))
      return new Outcome(false, "DEADLINE_PASSED", now(), view(s.quiz(), r));
    require(r.state().equals("IN_PROGRESS") && r.revision() == revision, 409, "小测答卷已变化");
    var selected = selected(s.quiz(), r);
    var merged = answers(r);
    for (var entry : changes.entrySet()) {
      var item = selected.items().get(entry.getKey());
      require(item != null, 400, "题位不属于本次小测");
      AnswerValidator.validate(item.content(), entry.getValue());
      if (entry.getValue() == null) merged.remove(entry.getKey());
      else merged.put(entry.getKey(), entry.getValue());
    }
    LocalDateTime time = now();
    if (!time.isBefore(r.deadlineAt()))
      return new Outcome(false, "DEADLINE_PASSED", time, view(s.quiz(), settle(s, r, time)));
    if (submit) {
      r = seal(s, r, selected, merged, "SUBMITTED", time.withNano(0), hash);
      boolean accepted = r.state().equals("SUBMITTED");
      return new Outcome(
          accepted, accepted ? "SUBMITTED" : "DEADLINE_PASSED", now(), view(s.quiz(), r));
    }
    require(db.save(r.id(), revision, encode(merged)) == 1, 409, "小测答卷已变化");
    return new Outcome(true, "SAVED", now(), view(s.quiz(), run(s, attempt)));
  }

  public void reconcile(ClassroomQuizMapper.Due due) {
    orgs.share(due.orgId());
    var s = assignedStudent(due.orgId(), due.quizId(), due.memberId());
    var runs = db.runs(due.orgId(), s.assignment().id());
    if (!runs.isEmpty()) settle(s, runs.getFirst(), now());
  }
}
