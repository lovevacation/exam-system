package com.lazy.examsystem.question.service;

import static com.lazy.examsystem.common.DomainException.require;
import static com.lazy.examsystem.question.model.QuestionContent.*;

import com.fasterxml.jackson.databind.*;
import com.lazy.examsystem.common.*;
import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.identity.service.OrganizationAccess;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.SpaceRows.*;
import com.lazy.examsystem.question.domain.QuestionValidator;
import com.lazy.examsystem.question.model.QuestionContent;
import com.lazy.examsystem.question.persistence.QuestionMapper;
import com.lazy.examsystem.question.persistence.QuestionRows.*;
import com.lazy.examsystem.space.service.SpaceAccess;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 管理题目草稿、版本、附件及跨空间复制。 */
@Service
@Transactional
public class QuestionService {
  private final OrganizationAccess organization;
  private final OrgMapper orgs;
  private final SpaceMapper spaces;
  private final QuestionMapper db;
  private final SpaceAccess access;
  private final ObjectMapper json;

  @Value("${exam.questions.max-content-bytes:262144}")
  private int maxContentBytes;

  @Value("${exam.questions.max-attachment-bytes:1048576}")
  private int maxAttachmentBytes;

  @Value("${exam.questions.max-draft-attachments:20}")
  private int maxAttachments;

  @Value("${exam.questions.max-org-attachment-bytes:268435456}")
  private long maxOrgBytes;

  @Value("${exam.questions.max-active-drafts:100}")
  private int maxDrafts;

  public QuestionService(
      OrganizationAccess organization,
      OrgMapper orgs,
      SpaceMapper spaces,
      QuestionMapper db,
      SpaceAccess access,
      ObjectMapper json) {
    this.organization = organization;
    this.orgs = orgs;
    this.spaces = spaces;
    this.db = db;
    this.access = access;
    this.json = json.copy().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
  }

  public record DraftView(
      String id,
      String questionId,
      String editorMemberId,
      String targetSpaceId,
      String targetDirectoryId,
      String sourceRefId,
      String baseVersionId,
      long revision,
      String state,
      QuestionContent content,
      String completedVersionId) {}

  public record Completed(
      String questionId, String versionId, String refId, long questionRevision) {}

  public record VersionView(
      String questionId,
      String refId,
      String versionId,
      int versionNo,
      String state,
      long questionRevision,
      PublicContent content) {}

  public record MaintenanceView(
      String questionId,
      String refId,
      String versionId,
      int versionNo,
      String state,
      long questionRevision,
      String activeDraftId,
      Long activeDraftRevision,
      QuestionContent content) {}

  public record VersionInfo(
      String id, int versionNo, String type, String title, java.time.LocalDateTime createdAt) {}

  public record BankItem(
      String questionId,
      String refId,
      String spaceId,
      String state,
      long questionRevision,
      String versionId,
      int versionNo,
      Type type,
      String title,
      List<String> tags,
      Difficulty difficulty) {}

  public record Page<T>(List<T> items, String nextCursor) {}

  public record Filter(
      String directoryId,
      Type type,
      String state,
      Difficulty difficulty,
      String tag,
      String query,
      String after,
      int limit) {}

  private static String id() {
    return UUID.randomUUID().toString();
  }

  public static String hash(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private String encode(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (Exception e) {
      throw new DomainException(400, "数据无法编码");
    }
  }

  private <T> T decode(String value, Class<T> type) {
    try {
      return json.readValue(value, type);
    } catch (Exception e) {
      throw new IllegalStateException("保存的题目结构不可解析", e);
    }
  }

  private String contentJson(QuestionContent value, boolean complete) {
    QuestionValidator.validate(value, complete);
    String encoded = encode(value);
    require(encoded.getBytes(StandardCharsets.UTF_8).length <= maxContentBytes, 400, "题目超过容量限制");
    return encoded;
  }

  private com.lazy.examsystem.persistence.Rows.Member member(String org, String actor) {
    return organization.member(org, actor);
  }

  private void lock(String org) {
    require(orgs.lock(org) != null, 404, "机构不存在");
  }

  private void maintainer(String org, String actor) {
    organization.requireCapability(org, actor, null, Capability.QUESTION_MAINTAIN);
  }

  private void audit(String org, String actor, String action, String target, String detail) {
    orgs.audit(id(), org, actor, action, target, detail);
  }

  private void target(String org, String actor, String space, String directory) {
    access.requireLevel(org, actor, space, 2, false);
    if (directory != null)
      require(spaces.directory(org, space, directory) != null, 404, "目录不属于目标空间");
  }

  private Ref reference(String org, String actor, String space, String ref, int level) {
    Ref f = access.requireReference(org, actor, space, ref, level);
    require(
        spaces.resource(org, f.resourceId()).type().equals("QUESTION")
            && db.head(org, f.resourceId()) != null,
        404,
        "不是题目引用");
    return f;
  }

  private void readEntry(String org, String actor, String space, boolean publicOnly) {
    if (publicOnly) {
      Space s = spaces.space(org, space);
      require(s != null && s.status() == Status.ACTIVE && s.publicRead(), 404, "空间不存在或不可访问");
    } else member(org, actor);
    access.requireLevel(org, publicOnly ? null : actor, space, 1, false);
  }

  /** 题库维护资格、当前草稿操作者与目标空间的权限分别核验。 */
  private Draft authorizeDraft(String org, String actor, String draft, boolean owned) {
    maintainer(org, actor);
    Draft d = db.draft(org, draft);
    require(d != null, 404, "草稿不存在");
    target(org, actor, d.targetSpaceId(), null);
    if (d.sourceRefId() != null) {
      Ref f = reference(org, actor, d.targetSpaceId(), d.sourceRefId(), 2);
      require(f.resourceId().equals(d.questionId()), 404, "草稿来源关系已失效");
    }
    if (owned) require(d.editorMemberId().equals(member(org, actor).id()), 404, "草稿不属于当前编辑者");
    return d;
  }

  private DraftView view(Draft d) {
    return new DraftView(
        d.id(),
        d.questionId(),
        d.editorMemberId(),
        d.targetSpaceId(),
        d.targetDirectoryId(),
        d.sourceRefId(),
        d.baseVersionId(),
        d.revision(),
        d.state(),
        d.contentJson() == null ? null : decode(d.contentJson(), QuestionContent.class),
        d.completedVersionId());
  }

  private String retry(String org, String actor, String operation, String key, Object args) {
    require(key != null && !key.isBlank() && key.length() <= 100, 400, "需要有效Idempotency-Key");
    String hash = hash(encode(args).getBytes(StandardCharsets.UTF_8));
    Receipt r = db.receipt(org, actor, operation, key);
    if (r == null) return null;
    require(r.requestHash().equals(hash), 409, "幂等键已用于不同请求");
    return r.targetId();
  }

  private void receipt(
      String org, String actor, String operation, String key, Object args, String draft) {
    db.receiptInsert(
        org, actor, operation, key, hash(encode(args).getBytes(StandardCharsets.UTF_8)), draft);
  }

  public DraftView create(
      String org, String actor, String space, String directory, Type type, String key) {
    lock(org);
    maintainer(org, actor);
    target(org, actor, space, directory);
    require(type != null, 400, "题型必填");
    var args = Arrays.asList(space, directory, type);
    String retry = retry(org, actor, "NEW_DRAFT", key, args);
    if (retry != null) return view(authorizeDraft(org, actor, retry, true));
    Draft d =
        newDraft(
            org,
            actor,
            space,
            directory,
            new QuestionContent(type, null, null, null, null, null, null));
    receipt(org, actor, "NEW_DRAFT", key, args, d.id());
    return view(d);
  }

  private Draft newDraft(
      String org, String actor, String space, String directory, QuestionContent content) {
    require(db.draftCount(org, member(org, actor).id()) < maxDrafts, 400, "未完成草稿数量超限");
    String question = id(), draft = id();
    db.register(org, question);
    db.insertHead(org, question);
    Draft d =
        new Draft(
            draft,
            org,
            question,
            member(org, actor).id(),
            space,
            directory,
            null,
            null,
            0,
            0,
            "ACTIVE",
            contentJson(content, false),
            null,
            null,
            null);
    db.insertDraft(d);
    db.activeDraft(org, question, draft);
    audit(org, actor, "CREATE_QUESTION_DRAFT", draft, "question=" + question + "; space=" + space);
    return d;
  }

  public DraftView edit(
      String org, String actor, String space, String ref, long questionRevision, String key) {
    lock(org);
    maintainer(org, actor);
    Ref f = reference(org, actor, space, ref, 2);
    Head h = db.head(org, f.resourceId());
    var args = Arrays.asList(space, ref, questionRevision);
    String retry = retry(org, actor, "EDIT_DRAFT", key, args);
    if (retry != null) return view(authorizeDraft(org, actor, retry, true));
    require(h.state().equals("ACTIVE") && h.revision() == questionRevision, 409, "题目已变化或已停用");
    require(h.activeDraftId() == null, 409, "已有编辑稿，请由有权者接手");
    require(db.draftCount(org, member(org, actor).id()) < maxDrafts, 400, "未完成草稿数量超限");
    Version v = db.version(org, h.id(), h.latestVersionId());
    Draft d =
        new Draft(
            id(),
            org,
            h.id(),
            member(org, actor).id(),
            space,
            f.directoryId(),
            ref,
            v.id(),
            h.revision(),
            0,
            "ACTIVE",
            encode(full(v)),
            null,
            null,
            null);
    db.insertDraft(d);
    db.activeDraft(org, h.id(), d.id());
    for (Link link : db.versionLinks(org, v.id()))
      db.draftLink(org, d.id(), link.attachmentId(), link.purpose());
    receipt(org, actor, "EDIT_DRAFT", key, args, d.id());
    audit(org, actor, "EDIT_QUESTION", d.id(), "baseVersion=" + v.id() + "; ref=" + ref);
    return view(d);
  }

  public DraftView copy(
      String org,
      String actor,
      String sourceSpace,
      String ref,
      String version,
      String targetSpace,
      String directory,
      String key) {
    lock(org);
    maintainer(org, actor);
    target(org, actor, targetSpace, directory);
    Ref f = reference(org, actor, sourceSpace, ref, 3);
    Head h = db.head(org, f.resourceId());
    require(h.state().equals("ACTIVE"), 409, "不能复制停用题目");
    Version v = version(org, h.id(), version);
    var args = Arrays.asList(sourceSpace, ref, version, targetSpace, directory);
    String retry = retry(org, actor, "COPY_DRAFT", key, args);
    if (retry != null) return view(authorizeDraft(org, actor, retry, true));
    Draft d = newDraft(org, actor, targetSpace, directory, full(v));
    for (Link link : db.versionLinks(org, v.id()))
      db.draftLink(org, d.id(), link.attachmentId(), link.purpose());
    receipt(org, actor, "COPY_DRAFT", key, args, d.id());
    return view(d);
  }

  @Transactional(readOnly = true)
  public DraftView draft(String org, String actor, String draft) {
    return view(authorizeDraft(org, actor, draft, true));
  }

  @Transactional(readOnly = true)
  public Page<DraftView> drafts(String org, String actor, String after, int limit) {
    maintainer(org, actor);
    paging(after, limit);
    List<DraftView> out = new ArrayList<>();
    var candidates = db.drafts(org, member(org, actor).id(), after, 200);
    String cursor = after;
    for (Draft d : candidates) {
      cursor = d.id();
      try {
        out.add(view(authorizeDraft(org, actor, d.id(), true)));
      } catch (DomainException e) {
        if (e.status() != 403 && e.status() != 404) throw e;
      }
      if (out.size() == limit) return new Page<>(out, cursor);
    }
    return new Page<>(out, candidates.size() == 200 ? cursor : null);
  }

  public DraftView save(
      String org, String actor, String draft, long revision, QuestionContent content) {
    lock(org);
    Draft d = authorizeDraft(org, actor, draft, true);
    require(d.state().equals("ACTIVE"), 409, "草稿已结束");
    String encoded = contentJson(content, false);
    validateFiles(org, d, content);
    require(db.save(org, draft, revision, encoded) == 1, 409, "草稿版本已变化");
    audit(org, actor, "SAVE_QUESTION_DRAFT", draft, "revision=" + revision);
    return view(db.draft(org, draft));
  }

  public DraftView takeover(String org, String actor, String draft, long revision, String reason) {
    return takeover(org, actor, draft, revision, reason, null, null);
  }

  public DraftView takeover(
      String org,
      String actor,
      String draft,
      long revision,
      String reason,
      String replacementSpace,
      String replacementRef) {
    lock(org);
    maintainer(org, actor);
    Draft d = db.draft(org, draft);
    require(d != null, 404, "草稿不存在");
    String space = d.targetSpaceId(), directory = d.targetDirectoryId(), ref = d.sourceRefId();
    if (replacementSpace == null && replacementRef == null) {
      authorizeDraft(org, actor, draft, false);
    } else {
      require(
          replacementSpace != null && replacementRef != null && d.baseVersionId() != null,
          400,
          "修订稿须同时提供替代空间和真实来源引用");
      Ref alternate = reference(org, actor, replacementSpace, replacementRef, 2);
      require(alternate.resourceId().equals(d.questionId()), 404, "替代引用必须指向同一题目");
      space = replacementSpace;
      directory = alternate.directoryId();
      ref = replacementRef;
    }
    require(
        reason != null && !reason.isBlank() && reason.length() <= 1000, 400, "接手理由必填且不超过1000字符");
    require(
        d.state().equals("ACTIVE")
            && db.takeover(org, draft, revision, member(org, actor).id(), space, directory, ref)
                == 1,
        409,
        "草稿版本或状态已变化");
    audit(
        org,
        actor,
        "TAKEOVER_QUESTION_DRAFT",
        draft,
        "previousEditor=" + d.editorMemberId() + "; sourceRef=" + ref + "; reason=" + reason);
    return view(db.draft(org, draft));
  }

  /** 完成草稿后生成新版本，既有版本仍可作为组卷来源。 */
  public Completed complete(String org, String actor, String draft, long revision) {
    lock(org);
    Draft d = authorizeDraft(org, actor, draft, true);
    Head h = db.head(org, d.questionId());
    if (d.state().equals("COMPLETED")) {
      require(Objects.equals(d.completionRevision(), revision), 409, "完成请求与原请求不一致");
      return completion(org, d, h);
    }
    require(
        d.state().equals("ACTIVE")
            && d.revision() == revision
            && Objects.equals(h.activeDraftId(), draft)
            && h.revision() == d.baseQuestionRevision(),
        409,
        "草稿或题目已变化");
    require(h.state().equals(d.baseVersionId() == null ? "DRAFT" : "ACTIVE"), 409, "题目已停用或状态不可完成");
    require(Objects.equals(h.latestVersionId(), d.baseVersionId()), 409, "来源版本已变化");
    QuestionContent content = decode(d.contentJson(), QuestionContent.class);
    contentJson(content, true);
    String bodyJson = encode(content.publicContent()), answersJson = encode(content.answers());
    validateFiles(org, d, content);
    int no =
        d.baseVersionId() == null ? 1 : version(org, h.id(), d.baseVersionId()).versionNo() + 1;
    String version = id();
    db.insertVersion(
        new Version(
            version,
            org,
            h.id(),
            no,
            content.type().name(),
            content.title(),
            encode(list(content.tags())),
            content.difficulty() == null ? null : content.difficulty().name(),
            bodyJson,
            answersJson,
            hash((bodyJson + "\n" + answersJson).getBytes(StandardCharsets.UTF_8)),
            null));
    for (var entry : content.attachmentIds().entrySet())
      for (String file : entry.getValue())
        db.versionLink(org, version, file, entry.getKey().name());
    target(org, actor, d.targetSpaceId(), d.targetDirectoryId());
    // 首次发布建立空间入口。已有题目完成新版本时沿用原引用。
    String completedRef = d.sourceRefId();
    if (d.baseVersionId() == null) {
      completedRef = id();
      spaces.insertRef(
          new Ref(completedRef, org, d.targetSpaceId(), d.targetDirectoryId(), h.id()));
      db.handoff(org, h.id());
    }
    require(
        db.publish(org, h.id(), version, h.revision()) == 1
            && db.complete(org, draft, revision, version, completedRef) == 1,
        409,
        "完成冲突");
    release(org, draft);
    audit(org, actor, "COMPLETE_QUESTION", h.id(), "version=" + version + "; draft=" + draft);
    return completion(org, db.draft(org, draft), db.head(org, h.id()));
  }

  private Completed completion(String org, Draft d, Head h) {
    Ref ref = spaces.ref(org, d.completedRefId());
    require(
        ref != null && ref.spaceId().equals(d.targetSpaceId()) && ref.resourceId().equals(h.id()),
        404,
        "完成后的空间入口已失效");
    return new Completed(h.id(), d.completedVersionId(), ref.id(), d.baseQuestionRevision() + 1);
  }

  public void discard(String org, String actor, String draft, long revision) {
    lock(org);
    var own = member(org, actor);
    Draft d = db.draft(org, draft);
    require(d != null && d.editorMemberId().equals(own.id()), 404, "草稿不属于当前编辑者");
    require(d.state().equals("ACTIVE") && d.revision() == revision, 409, "草稿已变化");
    require(db.discard(org, draft, revision) == 1, 409, "草稿已变化");
    db.activeDraft(org, d.questionId(), null);
    if (d.baseVersionId() == null) {
      db.state(org, d.questionId(), "DISCARDED", d.baseQuestionRevision());
      db.abandon(org, d.questionId());
    }
    release(org, draft);
    audit(org, actor, "DISCARD_QUESTION_DRAFT", draft, "revision=" + revision);
  }

  public DraftView retarget(
      String org, String actor, String draft, long revision, String space, String directory) {
    lock(org);
    Draft d = authorizeDraft(org, actor, draft, true);
    require(d.state().equals("ACTIVE") && d.baseVersionId() == null, 409, "只允许重选未完成新题的目标");
    target(org, actor, space, directory);
    require(db.plan(org, draft, revision, space, directory, null) == 1, 409, "草稿已变化");
    audit(org, actor, "RETARGET_QUESTION_DRAFT", draft, "space=" + space);
    return view(db.draft(org, draft));
  }

  public void state(
      String org, String actor, String space, String ref, long revision, String state) {
    lock(org);
    maintainer(org, actor);
    require(Set.of("ACTIVE", "RETIRED").contains(state), 400, "题目状态非法");
    Ref f = reference(org, actor, space, ref, 2);
    Head h = db.head(org, f.resourceId());
    require(
        Set.of("ACTIVE", "RETIRED").contains(h.state()) && h.revision() == revision,
        409,
        "题目状态或版本已变化");
    require(db.state(org, h.id(), state, revision) == 1, 409, "题目已变化");
    audit(org, actor, "SET_QUESTION_STATE", h.id(), "before=" + h.state() + "; after=" + state);
  }

  private Version version(String org, String question, String version) {
    Version v = db.version(org, question, version);
    require(v != null, 404, "题目版本不存在");
    return v;
  }

  private QuestionContent full(Version v) {
    return QuestionContent.combine(
        decode(v.bodyJson(), PublicContent.class), decode(v.answersJson(), Answers.class));
  }

  @Transactional(readOnly = true)
  public VersionView read(
      String org, String actor, String space, String ref, String version, boolean publicOnly) {
    readEntry(org, actor, space, publicOnly);
    Ref f = reference(org, publicOnly ? null : actor, space, ref, 1);
    Head h = db.head(org, f.resourceId());
    Version v = version(org, h.id(), version == null ? h.latestVersionId() : version);
    return new VersionView(
        h.id(),
        ref,
        v.id(),
        v.versionNo(),
        h.state(),
        h.revision(),
        decode(v.bodyJson(), PublicContent.class));
  }

  @Transactional(readOnly = true)
  public boolean canReadVersion(
      String org, String actor, String space, String ref, String version) {
    try {
      read(org, actor, space, ref, version, false);
      return true;
    } catch (DomainException ex) {
      if (ex.status() == 403 || ex.status() == 404) return false;
      throw ex;
    }
  }

  @Transactional(readOnly = true)
  public MaintenanceView maintenance(
      String org, String actor, String space, String ref, String version) {
    maintainer(org, actor);
    Ref f = reference(org, actor, space, ref, 2);
    Head h = db.head(org, f.resourceId());
    Version v = version(org, h.id(), version == null ? h.latestVersionId() : version);
    Long revision =
        h.activeDraftId() == null ? null : db.activeDraftRevision(org, h.activeDraftId());
    return new MaintenanceView(
        h.id(),
        ref,
        v.id(),
        v.versionNo(),
        h.state(),
        h.revision(),
        h.activeDraftId(),
        revision,
        full(v));
  }

  @Transactional(readOnly = true)
  public List<DraftAttachment> draftAttachments(String org, String actor, String draft) {
    authorizeDraft(org, actor, draft, true);
    return db.draftAttachments(org, draft);
  }

  @Transactional(readOnly = true)
  public List<VersionInfo> versions(
      String org,
      String actor,
      String space,
      String ref,
      boolean publicOnly,
      int after,
      int limit) {
    readEntry(org, actor, space, publicOnly);
    require(after >= 0 && limit >= 1 && limit <= 100, 400, "分页参数非法");
    Ref f = reference(org, publicOnly ? null : actor, space, ref, 1);
    return db.versions(org, f.resourceId(), after, limit).stream()
        .map(v -> new VersionInfo(v.id(), v.versionNo(), v.type(), v.title(), v.createdAt()))
        .toList();
  }

  private void paging(String after, int limit) {
    require(after != null && after.length() <= 36 && limit >= 1 && limit <= 100, 400, "分页参数非法");
  }

  private String like(String value) {
    return "%" + value.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
  }

  @Transactional(readOnly = true)
  public Page<BankItem> bank(String org, String actor, String space, boolean publicOnly, Filter f) {
    readEntry(org, actor, space, publicOnly);
    return bankAuthorized(org, List.of(space), f);
  }

  @Transactional(readOnly = true)
  public Page<BankItem> multiBank(String org, String actor, List<String> requested, Filter f) {
    member(org, actor);
    require(
        requested != null
            && !requested.isEmpty()
            && requested.size() <= 20
            && requested.stream().allMatch(Objects::nonNull),
        400,
        "请选择1至20个空间");
    var spaces = List.copyOf(new LinkedHashSet<>(requested));
    for (String space : spaces) access.requireLevel(org, actor, space, 1, false);
    require(f.directoryId() == null || spaces.size() == 1, 400, "目录过滤只适用于单一空间");
    return bankAuthorized(org, spaces, f);
  }

  private Page<BankItem> bankAuthorized(String org, List<String> selectedSpaces, Filter f) {
    paging(f.after(), f.limit());
    require(f.state() == null || Set.of("ACTIVE", "RETIRED").contains(f.state()), 400, "状态过滤非法");
    require(f.tag() == null || f.tag().length() <= 50, 400, "标签过长");
    require(f.query() == null || f.query().length() <= 200, 400, "搜索词过长");
    if (f.directoryId() != null)
      require(
          spaces.directory(org, selectedSpaces.getFirst(), f.directoryId()) != null, 404, "目录不存在");
    var rows =
        db.list(
            org,
            selectedSpaces,
            f.directoryId(),
            f.type() == null ? null : f.type().name(),
            f.state(),
            f.difficulty() == null ? null : f.difficulty().name(),
            f.tag() == null ? null : like(encode(f.tag())),
            f.query() == null ? null : like(f.query()),
            null,
            f.after(),
            f.limit() + 1);
    boolean more = rows.size() > f.limit();
    var selected = more ? rows.subList(0, f.limit()) : rows;
    var items =
        selected.stream()
            .map(
                r ->
                    new BankItem(
                        r.questionId(),
                        r.refId(),
                        spaces.ref(org, r.refId()).spaceId(),
                        r.state(),
                        r.questionRevision(),
                        r.versionId(),
                        r.versionNo(),
                        Type.valueOf(r.type()),
                        r.title(),
                        Arrays.asList(decode(r.tagsJson(), String[].class)),
                        r.difficulty() == null ? null : Difficulty.valueOf(r.difficulty())))
            .toList();
    return new Page<>(items, more ? items.getLast().questionId() : null);
  }

  private void validateFiles(String org, Draft d, QuestionContent content) {
    List<Link> links = db.draftLinks(org, d.id());
    for (var e : content.attachmentIds().entrySet())
      for (String file : e.getValue()) {
        require(
            links.stream()
                .anyMatch(
                    l -> l.attachmentId().equals(file) && l.purpose().equals(e.getKey().name())),
            400,
            "附件不属于草稿或用途不匹配");
        Attachment a = db.attachment(org, file);
        require(a != null && a.fileData() != null, 400, "附件已不可用");
      }
  }

  /** 释放草稿附件引用。版本或快照仍持有时，附件字节继续保留。 */
  private void release(String org, String draft) {
    List<Link> links = db.draftLinks(org, draft);
    db.releaseDraft(org, draft);
    for (Link l : links)
      if (db.fileHolds(org, l.attachmentId()) == 0) db.purgeFile(org, l.attachmentId());
  }

  public AttachmentMeta upload(
      String org,
      String actor,
      String draft,
      long revision,
      Purpose purpose,
      String name,
      String mime,
      byte[] bytes) {
    lock(org);
    Draft d = authorizeDraft(org, actor, draft, true);
    require(d.state().equals("ACTIVE") && d.revision() == revision, 409, "草稿已变化");
    require(
        purpose != null && bytes != null && bytes.length > 0 && bytes.length <= maxAttachmentBytes,
        400,
        "附件用途或大小非法");
    require(
        name != null
            && !name.isBlank()
            && name.length() <= 200
            && !name.matches("(?s).*[\\p{Cntrl}/\\\\].*"),
        400,
        "附件名称非法");
    require(validFile(mime, bytes), 400, "仅接受签名匹配的PNG/JPEG/GIF/WebP图片或PDF");
    require(db.draftLinks(org, draft).size() < maxAttachments, 400, "草稿附件数量超限");
    require(bytes.length <= maxOrgBytes - db.storedBytes(org), 413, "机构附件容量已满");
    Attachment a =
        new Attachment(
            id(), org, member(org, actor).id(), name, mime, bytes.length, hash(bytes), bytes);
    db.insertAttachment(a);
    db.draftLink(org, draft, a.id(), purpose.name());
    audit(
        org,
        actor,
        "UPLOAD_QUESTION_ATTACHMENT",
        a.id(),
        "draft=" + draft + "; purpose=" + purpose);
    return new AttachmentMeta(a.id(), a.fileName(), a.mimeType(), a.byteSize(), a.sha256());
  }

  private boolean validFile(String mime, byte[] bytes) {
    if (mime == null) return false;
    String prefix = new String(bytes, 0, Math.min(bytes.length, 16), StandardCharsets.ISO_8859_1);
    return switch (mime) {
      case "image/png" ->
          bytes.length >= 8
              && Arrays.equals(
                  Arrays.copyOf(bytes, 8), new byte[] {(byte) 137, 80, 78, 71, 13, 10, 26, 10});
      case "image/jpeg" ->
          bytes.length >= 3
              && (bytes[0] & 255) == 255
              && (bytes[1] & 255) == 216
              && (bytes[2] & 255) == 255;
      case "image/gif" -> prefix.startsWith("GIF87a") || prefix.startsWith("GIF89a");
      case "image/webp" ->
          bytes.length >= 12 && prefix.startsWith("RIFF") && prefix.substring(8, 12).equals("WEBP");
      case "application/pdf" -> prefix.startsWith("%PDF-");
      default -> false;
    };
  }

  @Transactional(readOnly = true)
  public Attachment draftFile(String org, String actor, String draft, String file) {
    Draft d = authorizeDraft(org, actor, draft, true);
    require(
        d.state().equals("ACTIVE")
            && db.draftLinks(org, draft).stream().anyMatch(l -> l.attachmentId().equals(file)),
        404,
        "草稿附件不存在");
    return file(org, file);
  }

  @Transactional(readOnly = true)
  public Attachment versionFile(
      String org,
      String actor,
      String space,
      String ref,
      String version,
      String file,
      boolean answer,
      boolean publicOnly) {
    read(org, actor, space, ref, version, publicOnly);
    if (answer) {
      require(!publicOnly, 404, "附件不可访问");
      maintenance(org, actor, space, ref, version);
    }
    // 下载时还要校验该题目版本是否按指定用途引用附件，仅有附件 ID 不能通过。
    String purpose = answer ? "ANSWER" : "BODY";
    require(
        db.versionLinks(org, version).stream()
            .anyMatch(l -> l.attachmentId().equals(file) && l.purpose().equals(purpose)),
        404,
        "版本附件不存在或不可访问");
    return file(org, file);
  }

  private Attachment file(String org, String id) {
    Attachment a = db.attachment(org, id);
    require(a != null && a.fileData() != null, 404, "附件不可用");
    return a;
  }
}
