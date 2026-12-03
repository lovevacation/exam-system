package com.lazy.examsystem.paper.service;

import static com.lazy.examsystem.common.DomainException.require;
import static com.lazy.examsystem.paper.model.PaperModel.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.*;
import com.lazy.examsystem.paper.domain.PaperRules;
import com.lazy.examsystem.paper.model.PaperSnapshotModel;
import com.lazy.examsystem.paper.model.PaperSnapshotModel.*;
import com.lazy.examsystem.paper.persistence.PaperRows.Paper;
import com.lazy.examsystem.paper.persistence.PaperSnapshotMapper;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.question.domain.QuestionValidator;
import com.lazy.examsystem.question.model.QuestionContent;
import com.lazy.examsystem.question.model.QuestionContent.Answers;
import com.lazy.examsystem.question.model.QuestionContent.PublicContent;
import com.lazy.examsystem.question.model.QuestionContent.Purpose;
import com.lazy.examsystem.question.persistence.QuestionCatalog;
import com.lazy.examsystem.question.persistence.QuestionRows.Attachment;
import com.lazy.examsystem.question.service.QuestionService;
import com.lazy.examsystem.space.service.SpaceAccess;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Internal storage. Callers must authorize the owning paper/business and serialize writes on org.
 */
@Service
public class PaperSnapshotStore {
  private final PaperSnapshotMapper db;
  private final QuestionCatalog questions;
  private final SpaceMapper spaces;
  private final SpaceAccess access;
  private final ObjectMapper json;

  @Value("${exam.papers.max-snapshot-bytes:16777216}")
  private long maxBytes;

  @Value("${exam.questions.max-content-bytes:262144}")
  private long maxItemBytes;

  public PaperSnapshotStore(
      PaperSnapshotMapper db,
      QuestionCatalog questions,
      SpaceMapper spaces,
      SpaceAccess access,
      ObjectMapper json) {
    this.db = db;
    this.questions = questions;
    this.spaces = spaces;
    this.access = access;
    this.json = json.copy().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
  }

  private String encode(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private <T> T decode(String raw, Class<T> type) {
    try {
      return json.readValue(raw, type);
    } catch (Exception e) {
      throw new IllegalStateException("试卷快照不可解析", e);
    }
  }

  public Row get(String org, String paper, String id) {
    return get(org, paper, id, "BUSINESS");
  }

  public Row get(String org, String paper, String id, String stage) {
    Row row = db.snapshot(org, paper, id);
    var resource = spaces.resource(org, id);
    require(
        row != null
            && resource != null
            && resource.available()
            && resource.type().equals("SNAPSHOT")
            && resource.stage().equals(stage),
        404,
        "快照不存在或不可访问");
    return row;
  }

  /** 仅读取可用于卷面缓存的题面及计分元数据。调用方负责鉴权和阶段校验。 */
  public View publicView(String org, String snapshot) {
    var row = db.publicSnapshot(org, snapshot);
    require(row != null, 404, "快照不存在或不可访问");
    return new View(
        row.id(),
        row.paperId(),
        row.snapshotNo(),
        row.fromRevision(),
        row.title(),
        row.maxScore(),
        decode(row.bodyJson(), Body.class),
        row.createdAt());
  }

  /** 评分标准单独读取，供具有业务访问权限的服务使用。题面缓存只使用 publicView。 */
  public Map<String, Answers> answerKey(String org, String snapshot) {
    String raw = db.answerJson(org, snapshot);
    require(raw != null, 404, "快照答案不可用");
    try {
      return json.readValue(raw, new TypeReference<Map<String, Answers>>() {});
    } catch (java.io.IOException e) {
      throw new IllegalStateException("快照答案不可解析", e);
    }
  }

  public void validate(Row row) {
    var saved = load(row);
    var positions = PaperRules.positions(saved.body().structure());
    require(
        !positions.isEmpty()
            && positions.size() == saved.items().size()
            && row.maxScore().signum() > 0,
        409,
        "快照不完整");
    for (var pos : positions) {
      var item = saved.items().get(pos.key());
      require(item != null && saved.answers().containsKey(pos.key()), 409, "快照题项或答案缺失");
      var full = content(saved, pos.key());
      var points = PaperRules.grading(pos.group(), item.content());
      require(points.equals(item.source().gradingPoints()), 409, "快照分值不一致");
      for (var entry : full.attachmentIds().entrySet())
        for (String file : entry.getValue())
          file(saved, pos.key(), file, entry.getKey() == QuestionContent.Purpose.ANSWER);
    }
    require(PaperRules.total(positions).compareTo(row.maxScore()) == 0, 409, "快照总分不一致");
  }

  public record Saved(Row row, Body body, Map<String, Answers> answers, Map<String, Item> items) {}

  public Saved load(String org, String paper, String id) {
    return load(get(org, paper, id));
  }

  public Saved load(Row row) {
    Body body = decode(row.bodyJson(), Body.class);
    try {
      Map<String, Answers> answers =
          json.readValue(row.answersJson(), new TypeReference<Map<String, Answers>>() {});
      Map<String, Item> items = new HashMap<>();
      body.items().forEach(i -> items.put(i.position(), i));
      return new Saved(row, body, answers, items);
    } catch (Exception e) {
      throw new IllegalStateException("快照答案不可解析", e);
    }
  }

  public Body body(Row row) {
    return decode(row.bodyJson(), Body.class);
  }

  public PaperSnapshotModel.View view(Row row) {
    return new PaperSnapshotModel.View(
        row.id(),
        row.paperId(),
        row.snapshotNo(),
        row.fromRevision(),
        row.title(),
        row.maxScore(),
        body(row),
        row.createdAt());
  }

  public List<Info> list(String org, String paper, int after, int limit) {
    require(after >= 0 && limit >= 1 && limit <= 100, 400, "分页参数非法");
    return db.list(org, paper, after, limit);
  }

  public static boolean sameSource(Selection a, Selection b) {
    return a != null
        && b != null
        && Objects.equals(a.questionId(), b.questionId())
        && Objects.equals(a.versionId(), b.versionId())
        && Objects.equals(a.spaceId(), b.spaceId())
        && Objects.equals(a.refId(), b.refId());
  }

  public Item boundItem(Saved saved, String position, Selection selection) {
    Item item = saved.items().get(position);
    require(
        item != null && sameSource(saved.body().selections().get(position), selection),
        404,
        "快照题位关联不符");
    return item;
  }

  public QuestionContent content(Saved saved, String position) {
    Item item = saved.items().get(position);
    require(item != null && saved.answers().containsKey(position), 404, "快照内容不可用");
    return QuestionContent.combine(item.content(), saved.answers().get(position));
  }

  public String submissionHash(Submission submission) {
    String raw = encode(submission);
    require(raw.getBytes(StandardCharsets.UTF_8).length <= maxBytes, 400, "整卷提交超过容量上限");
    return QuestionService.hash(raw.getBytes(StandardCharsets.UTF_8));
  }

  public Row capture(
      String org,
      String actor,
      Paper paper,
      String title,
      Structure structure,
      Map<String, Selection> selections,
      Map<String, QuestionContent> submitted,
      String submissionHash) {
    List<Position> positions = PaperRules.positions(structure);
    require(
        !positions.isEmpty()
            && selections
                .keySet()
                .equals(new HashSet<>(positions.stream().map(Position::key).toList()))
            && PaperRules.total(positions).signum() > 0,
        422,
        "提交前须填满所有题位且总分大于0");
    if (submitted != null)
      require(submitted.keySet().equals(selections.keySet()), 400, "整卷内容与题位不一致");
    String snapshotId = UUID.randomUUID().toString();
    Map<String, Saved> bases = new HashMap<>();
    Set<String> distinct = new HashSet<>();
    List<Item> items = new ArrayList<>();
    Map<String, Answers> answers = new TreeMap<>();
    Map<String, Map<Purpose, Set<String>>> files = new LinkedHashMap<>();
    for (Position position : positions) {
      Selection selection = selections.get(position.key());
      require(distinct.add(selection.questionId()), 409, "整卷存在重复逻辑题");
      var ref = access.requireReference(org, actor, selection.spaceId(), selection.refId(), 1);
      require(
          ref.resourceId().equals(selection.questionId())
              && spaces.resource(org, ref.resourceId()).type().equals("QUESTION"),
          404,
          "题目来源关联不符");
      var head = questions.head(org, selection.questionId());
      require(head != null && head.state().equals("ACTIVE"), 409, "原题不存在或已停用");
      var version = questions.version(org, head.id(), selection.versionId());
      require(version != null, 404, "原题版本已不存在");
      QuestionContent source =
          QuestionContent.combine(
              decode(version.bodyJson(), PublicContent.class),
              decode(version.answersJson(), Answers.class));
      QuestionContent content = submitted == null ? source : submitted.get(position.key());
      if (submitted == null && selection.contentSnapshotId() != null) {
        Saved base =
            bases.computeIfAbsent(selection.contentSnapshotId(), sid -> load(org, paper.id(), sid));
        boundItem(base, position.key(), selection);
        content = content(base, position.key());
      }
      QuestionValidator.validate(content, true);
      require(content.type() == source.type(), 400, "整卷中的题型不能伪装成另一种源题型");
      String full = encode(content);
      require(full.getBytes(StandardCharsets.UTF_8).length <= maxItemBytes, 400, "快照题目超过容量上限");
      require(
          PaperRules.matches(
              position.group(), content.type(), content.tags(), content.difficulty()),
          400,
          "快照题目不符合题组约束");
      var points = PaperRules.grading(position.group(), content.publicContent());
      var links = questions.versionLinks(org, version.id());
      var ids = content.attachmentIds();
      for (var entry : ids.entrySet())
        for (String file : entry.getValue()) {
          boolean sourceFile =
              links.stream()
                  .anyMatch(
                      l ->
                          l.attachmentId().equals(file)
                              && l.purpose().equals(entry.getKey().name()));
          require(
              sourceFile || db.paperFileHolds(org, paper.id(), file, entry.getKey().name()) > 0,
              400,
              "附件不属于源版本或本试卷已有快照");
          Attachment a = questions.attachment(org, file);
          require(a != null && a.fileData() != null, 404, "快照附件已不可用");
        }
      boolean edited =
          !json.valueToTree(content.publicContent())
                  .equals(json.valueToTree(source.publicContent()))
              || !json.valueToTree(content.answers()).equals(json.valueToTree(source.answers()));
      Selection savedSelection =
          new Selection(
              selection.questionId(),
              selection.versionId(),
              selection.spaceId(),
              selection.refId(),
              selection.origin(),
              selection.locked(),
              selection.sourceWeight(),
              points,
              snapshotId);
      items.add(new Item(position.key(), savedSelection, content.publicContent(), edited));
      answers.put(position.key(), content.answers());
      files.put(position.key(), ids);
    }
    String bodyJson = encode(new Body(title, structure, items)), answersJson = encode(answers);
    require(
        (long) bodyJson.getBytes(StandardCharsets.UTF_8).length
                + answersJson.getBytes(StandardCharsets.UTF_8).length
            <= maxBytes,
        400,
        "整卷快照超过容量上限");
    Row row =
        new Row(
            snapshotId,
            org,
            paper.id(),
            db.nextNumber(org, paper.id()),
            paper.revision(),
            1,
            title,
            PaperRules.total(positions),
            bodyJson,
            answersJson,
            QuestionService.hash((bodyJson + "\n" + answersJson).getBytes(StandardCharsets.UTF_8)),
            submissionHash,
            null);
    db.register(org, snapshotId);
    db.insert(row);
    for (var entry : files.entrySet())
      for (var purpose : entry.getValue().entrySet())
        for (String file : purpose.getValue())
          db.retain(org, snapshotId, entry.getKey(), file, purpose.getKey().name());
    return get(org, paper.id(), snapshotId);
  }

  public Attachment file(Row snapshot, String position, String file, boolean answer) {
    require(
        body(snapshot).items().stream().anyMatch(i -> i.position().equals(position)),
        404,
        "快照题位不存在");
    return fileData(snapshot, position, file, answer);
  }

  public Attachment file(Saved saved, String position, String file, boolean answer) {
    require(saved.items().containsKey(position), 404, "快照题位不存在");
    return fileData(saved.row(), position, file, answer);
  }

  private Attachment fileData(Row snapshot, String position, String file, boolean answer) {
    return fileData(snapshot.orgId(), snapshot.id(), position, file, answer);
  }

  public Attachment bodyFile(String org, View view, String position, String file) {
    require(
        view.body().items().stream().anyMatch(i -> position.equals(i.position())), 404, "快照题位不存在");
    return fileData(org, view.id(), position, file, false);
  }

  private Attachment fileData(
      String org, String snapshot, String position, String file, boolean answer) {
    require(
        db.holds(org, snapshot, position, file, answer ? "ANSWER" : "BODY") == 1,
        404,
        "附件不属于该快照题位");
    Attachment a = questions.attachment(org, file);
    require(a != null && a.fileData() != null, 404, "附件不可用");
    return a;
  }
}
