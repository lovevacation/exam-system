package com.lazy.examsystem;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.lazy.examsystem.common.*;
import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.organization.service.OrganizationService;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.Rows.*;
import com.lazy.examsystem.persistence.SpaceRows.*;
import com.lazy.examsystem.question.model.QuestionContent;
import com.lazy.examsystem.question.model.QuestionContent.*;
import com.lazy.examsystem.question.persistence.QuestionMapper;
import com.lazy.examsystem.question.service.QuestionService;
import com.lazy.examsystem.question.service.QuestionService.*;
import com.lazy.examsystem.space.service.SpaceService;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:questions;DB_CLOSE_DELAY=-1",
      "exam.bootstrap.login=",
      "exam.bootstrap.password="
    })
@AutoConfigureMockMvc
class QuestionBankIntegrationTest {
  @Autowired QuestionService questions;
  @Autowired OrganizationService orgs;
  @Autowired SpaceService spaces;
  @Autowired OrgMapper db;
  @Autowired SpaceMapper refs;
  @Autowired QuestionMapper qdb;
  @Autowired PasswordEncoder encoder;
  @Autowired ObjectMapper json;
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate sql;
  String platform, admin, org, root, manager, space;

  @BeforeEach
  void setup() {
    platform = UUID.randomUUID().toString();
    db.insertAccount(
        new Account(platform, platform, encoder.encode("test-password-123"), true, true));
    admin = orgs.createAccount(platform, UUID.randomUUID().toString(), "test-password-123");
    var o = orgs.create(platform, "题库测试", admin);
    org = o.id();
    root = o.rootNodeId();
    manager = db.roles(org).getFirst().id();
    space = orgs.createSpace(org, admin, manager, "题库");
  }

  String key() {
    return UUID.randomUUID().toString();
  }

  QuestionContent parse(String value) {
    try {
      return json.readValue(value, QuestionContent.class);
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }

  QuestionContent single() {
    return parse(
        """
{"type":"SINGLE","title":"加法","tags":["基础","数学"],"difficulty":"EASY","body":{"text":"一加一？","options":[{"id":"a","text":"二"},{"id":"b","text":"三"}]},"solution":{"optionId":"a"},"analysis":"SECRET-EXPLANATION"}
""");
  }

  QuestionContent withFile(QuestionContent c, Purpose purpose, String file) {
    ObjectNode n = json.valueToTree(c);
    ObjectNode section = (ObjectNode) n.get(purpose == Purpose.BODY ? "body" : "solution");
    section.putArray("attachments").add(file);
    return json.convertValue(n, QuestionContent.class);
  }

  DraftView saved(QuestionContent c) {
    var d = questions.create(org, admin, space, null, c.type(), key());
    return questions.save(org, admin, d.id(), 0, c);
  }

  Completed finished() {
    var d = saved(single());
    return questions.complete(org, admin, d.id(), d.revision());
  }

  void publish() {
    Space s = refs.space(org, space);
    spaces.update(org, admin, space, s.revision(), s.name(), s.description(), Status.ACTIVE, true);
  }

  Filter filter(String directory, Type type, String state, String tag, String query) {
    return new Filter(directory, type, state, null, tag, query, "", 20);
  }

  record Person(String account, String role) {}

  Person person(int level, boolean maintain) {
    String a = orgs.createAccount(platform, key(), "test-password-123");
    var m = orgs.addMember(org, admin, manager, a, "测试人员");
    var r = orgs.addRole(org, admin, manager, root, null, "测试身份");
    if (maintain) orgs.configure(org, admin, manager, r.id(), Capability.QUESTION_MAINTAIN, true);
    orgs.configureSpace(org, admin, manager, r.id(), space, level);
    orgs.appointment(org, admin, manager, r.id(), m.id(), true);
    return new Person(a, r.id());
  }

  @Test
  void publicSpaceDoesNotExposeUnfinishedDraft() {
    publish();
    var d = saved(single());
    assertTrue(
        questions
            .bank(org, null, space, true, filter(null, null, null, null, null))
            .items()
            .isEmpty());
    assertTrue(spaces.refs(org, null, space, true, 20, 0).isEmpty());
    assertThrows(DomainException.class, () -> questions.draft(org, platform, d.id()));
  }

  @Test
  void completionIsAtomicAndRetryCreatesOneVersion() {
    var d = saved(single());
    var first = questions.complete(org, admin, d.id(), 1);
    assertEquals(first, questions.complete(org, admin, d.id(), 1));
    assertEquals(1, questions.versions(org, admin, space, first.refId(), false, 0, 20).size());
    assertEquals("SPACE", refs.resource(org, first.questionId()).stage());
    assertNull(qdb.draft(org, d.id()).contentJson());
    assertThrows(DomainException.class, () -> questions.save(org, admin, d.id(), 2, single()));
  }

  @Test
  void revokedTargetCannotCompleteAndNoPartialVersionRemains() {
    var d = saved(single());
    orgs.configureSpace(org, admin, manager, manager, space, 1);
    assertThrows(DomainException.class, () -> questions.complete(org, admin, d.id(), 1));
    assertNull(qdb.head(org, d.questionId()).latestVersionId());
    assertTrue(qdb.versions(org, d.questionId(), 0, 20).isEmpty());
    assertEquals(0, refs.refCount(org, space));
    assertEquals("ACTIVE", qdb.draft(org, d.id()).state());
  }

  @Test
  void requiresBothFunctionAndSpaceMaintenance() {
    Person noFunction = person(2, false);
    Person noSpace = person(1, true);
    assertThrows(
        DomainException.class,
        () -> questions.create(org, noFunction.account(), space, null, Type.TEXT, key()));
    assertThrows(
        DomainException.class,
        () -> questions.create(org, noSpace.account(), space, null, Type.TEXT, key()));
  }

  @Test
  void publicProjectionNeverContainsAnswersAnalysisOrHash() throws Exception {
    var c = finished();
    publish();
    var login = httpBasic(db.account(admin).loginKey(), "test-password-123");
    mvc.perform(get("/api/public/organizations/" + org + "/spaces/" + space + "/questions/refs/" + c.refId()))
        .andExpect(status().isUnauthorized());
    String response =
        mvc.perform(
                get(
                    "/api/public/organizations/"
                        + org
                        + "/spaces/"
                        + space
                        + "/questions/refs/"
                        + c.refId()).with(login))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertFalse(response.contains("solution"));
    assertFalse(response.contains("analysis"));
    assertFalse(response.contains("SECRET-EXPLANATION"));
    assertFalse(response.contains("contentHash"));
    mvc.perform(
            get(
                "/api/public/organizations/"
                    + org
                    + "/spaces/"
                    + space
                    + "/questions/refs/"
                    + c.refId()
                    + "/maintenance").with(login))
        .andExpect(status().isNotFound());
  }

  @Test
  void maintainerGetsAnswerButReaderCannot() {
    var c = finished();
    Person reader = person(1, true);
    assertThrows(
        DomainException.class,
        () -> questions.maintenance(org, reader.account(), space, c.refId(), null));
    assertEquals(
        "a",
        questions.maintenance(org, admin, space, c.refId(), null).content().solution().optionId());
    assertEquals(
        "加法",
        questions.read(org, reader.account(), space, c.refId(), null, false).content().title());
  }

  @Test
  void revisionsProduceImmutableHistoryAndSharedLatest() {
    var first = finished();
    String other = orgs.createSpace(org, admin, manager, "共享题库");
    var shared = spaces.attach(org, admin, other, first.refId(), null);
    var d = questions.edit(org, admin, space, first.refId(), 1, key());
    ObjectNode content = json.valueToTree(single());
    content.put("title", "新版标题");
    d = questions.save(org, admin, d.id(), 0, json.convertValue(content, QuestionContent.class));
    var second = questions.complete(org, admin, d.id(), d.revision());
    assertNotEquals(first.versionId(), second.versionId());
    assertEquals(
        "加法",
        questions
            .read(org, admin, space, first.refId(), first.versionId(), false)
            .content()
            .title());
    assertEquals(
        "新版标题", questions.read(org, admin, other, shared.id(), null, false).content().title());
  }

  @Test
  void staleWritesAndSecondActiveEditorAreRejected() {
    var c = finished();
    var d = questions.edit(org, admin, space, c.refId(), 1, key());
    assertThrows(
        DomainException.class, () -> questions.edit(org, admin, space, c.refId(), 1, key()));
    questions.save(org, admin, d.id(), 0, single());
    assertThrows(DomainException.class, () -> questions.save(org, admin, d.id(), 0, single()));
    assertThrows(DomainException.class, () -> questions.complete(org, admin, d.id(), 0));
  }

  @Test
  void takeoverInvalidatesOldOwnerAndOldRevision() {
    var d = saved(single());
    Person writer = person(2, true);
    var taken = questions.takeover(org, writer.account(), d.id(), 1, "接手编辑");
    assertEquals(2, taken.revision());
    assertThrows(DomainException.class, () -> questions.draft(org, admin, d.id()));
    assertThrows(DomainException.class, () -> questions.save(org, admin, d.id(), 1, single()));
    assertThrows(
        DomainException.class, () -> questions.save(org, writer.account(), d.id(), 1, single()));
    questions.save(org, writer.account(), d.id(), 2, single());
  }

  @Test
  void missingReferencePreventsEditCompletionButOwnerCanDiscard() {
    var c = finished();
    var d = questions.edit(org, admin, space, c.refId(), 1, key());
    spaces.removeRef(org, admin, space, c.refId());
    assertThrows(DomainException.class, () -> questions.complete(org, admin, d.id(), 0));
    questions.discard(org, admin, d.id(), 0);
    assertNull(qdb.head(org, c.questionId()).activeDraftId());
    assertEquals(1, qdb.versions(org, c.questionId(), 0, 20).size());
  }

  @Test
  void retiredQuestionRemainsReadableButCannotBeEditedUntilRestored() {
    var c = finished();
    questions.state(org, admin, space, c.refId(), 1, "RETIRED");
    assertEquals("RETIRED", questions.read(org, admin, space, c.refId(), null, false).state());
    assertThrows(
        DomainException.class, () -> questions.edit(org, admin, space, c.refId(), 2, key()));
    assertEquals(
        1,
        questions
            .bank(org, admin, space, false, filter(null, null, "RETIRED", null, null))
            .items()
            .size());
    questions.state(org, admin, space, c.refId(), 2, "ACTIVE");
    questions.edit(org, admin, space, c.refId(), 3, key());
  }

  @Test
  void bankDeduplicatesDirectoryReferencesAndFiltersWithoutSearchingAnswers() {
    var c = finished();
    var directory = spaces.createDirectory(org, admin, space, null, "章节");
    spaces.attach(org, admin, space, c.refId(), directory.id());
    assertEquals(
        1,
        questions
            .bank(org, admin, space, false, filter(null, null, null, null, null))
            .items()
            .size());
    assertEquals(
        1,
        questions
            .bank(
                org, admin, space, false, filter(directory.id(), Type.SINGLE, "ACTIVE", "数学", "加法"))
            .items()
            .size());
    assertTrue(
        questions
            .bank(org, admin, space, false, filter(null, null, null, null, "SECRET-EXPLANATION"))
            .items()
            .isEmpty());
    assertTrue(
        questions
            .bank(org, admin, space, false, filter(null, null, null, "不存在", null))
            .items()
            .isEmpty());
  }

  @Test
  void cannotBorrowAnotherSpaceOrWrongQuestionVersion() {
    var a = finished();
    var b = finished();
    String other = orgs.createSpace(org, admin, manager, "无引用空间");
    assertThrows(
        DomainException.class, () -> questions.read(org, admin, other, a.refId(), null, false));
    assertThrows(
        DomainException.class,
        () -> questions.read(org, admin, space, a.refId(), b.versionId(), false));
    String different = orgs.create(platform, "其他机构", admin).id();
    assertThrows(
        DomainException.class,
        () -> questions.read(different, admin, space, a.refId(), a.versionId(), false));
  }

  @Test
  void createIdempotencyChecksPayloadAndCurrentAuthority() {
    String key = key();
    var d = questions.create(org, admin, space, null, Type.TEXT, key);
    assertEquals(d.id(), questions.create(org, admin, space, null, Type.TEXT, key).id());
    assertThrows(
        DomainException.class, () -> questions.create(org, admin, space, null, Type.SINGLE, key));
    orgs.configureSpace(org, admin, manager, manager, space, 0);
    assertThrows(
        DomainException.class, () -> questions.create(org, admin, space, null, Type.TEXT, key));
  }

  @Test
  void copyRequiresManageAndCreatesIndependentQuestion() {
    var c = finished();
    Person reader = person(1, true);
    assertThrows(
        DomainException.class,
        () ->
            questions.copy(
                org, reader.account(), space, c.refId(), c.versionId(), space, null, key()));
    var copy = questions.copy(org, admin, space, c.refId(), c.versionId(), space, null, key());
    var completed = questions.complete(org, admin, copy.id(), 0);
    assertNotEquals(c.questionId(), completed.questionId());
    assertEquals(
        "a",
        questions
            .maintenance(org, admin, space, completed.refId(), null)
            .content()
            .solution()
            .optionId());
  }

  @Test
  void discardDoesNotDeleteExistingVersionAndCleansUnretainedNewUpload() {
    var d = questions.create(org, admin, space, null, Type.TEXT, key());
    var file =
        questions.upload(org, admin, d.id(), 0, Purpose.BODY, "image.png", "image/png", png());
    questions.discard(org, admin, d.id(), 0);
    assertNull(qdb.attachment(org, file.id()).fileData());
    assertFalse(refs.resource(org, d.questionId()).available());
    var c = finished();
    var edit = questions.edit(org, admin, space, c.refId(), 1, key());
    questions.discard(org, admin, edit.id(), 0);
    assertEquals(
        "a",
        questions.maintenance(org, admin, space, c.refId(), null).content().solution().optionId());
  }

  byte[] png() {
    return new byte[] {(byte) 137, 80, 78, 71, 13, 10, 26, 10, 1, 2, 3};
  }

  @Test
  void bodyAndAnswerAttachmentAccessAreSeparatedAcrossPublicAndPrivatePaths() throws Exception {
    var d = questions.create(org, admin, space, null, Type.SINGLE, key());
    var body =
        questions.upload(org, admin, d.id(), 0, Purpose.BODY, "body.png", "image/png", png());
    var answer =
        questions.upload(
            org,
            admin,
            d.id(),
            0,
            Purpose.ANSWER,
            "answer.pdf",
            "application/pdf",
            "%PDF-1.4\nANSWER".getBytes());
    questions.save(
        org,
        admin,
        d.id(),
        0,
        withFile(withFile(single(), Purpose.BODY, body.id()), Purpose.ANSWER, answer.id()));
    var c = questions.complete(org, admin, d.id(), 1);
    publish();
    String base =
        "/api/public/organizations/"
            + org
            + "/spaces/"
            + space
            + "/questions/refs/"
            + c.refId()
            + "/versions/"
            + c.versionId()
            + "/attachments/";
    var login = httpBasic(db.account(admin).loginKey(), "test-password-123");
    mvc.perform(get(base + body.id())).andExpect(status().isUnauthorized());
    mvc.perform(get(base + body.id()).with(login))
        .andExpect(status().isOk())
        .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    mvc.perform(get(base + answer.id() + "?answer=true").with(login)).andExpect(status().isNotFound());
    Person reader = person(1, false);
    assertThrows(
        DomainException.class,
        () ->
            questions.versionFile(
                org, reader.account(), space, c.refId(), c.versionId(), answer.id(), true, false));
    assertArrayEquals(
        "%PDF-1.4\nANSWER".getBytes(),
        questions
            .versionFile(org, admin, space, c.refId(), c.versionId(), answer.id(), true, false)
            .fileData());
  }

  @Test
  void attachmentsAreNotReusableByGuessedIdOrWrongPurpose() {
    var first = questions.create(org, admin, space, null, Type.SINGLE, key());
    var secret =
        questions.upload(
            org,
            admin,
            first.id(),
            0,
            Purpose.ANSWER,
            "secret.pdf",
            "application/pdf",
            "%PDF-1.4\nS".getBytes());
    var other = questions.create(org, admin, space, null, Type.SINGLE, key());
    assertThrows(
        DomainException.class,
        () ->
            questions.save(
                org, admin, other.id(), 0, withFile(single(), Purpose.ANSWER, secret.id())));
    assertThrows(
        DomainException.class,
        () ->
            questions.save(
                org, admin, first.id(), 0, withFile(single(), Purpose.BODY, secret.id())));
    assertThrows(
        DomainException.class,
        () ->
            questions.upload(
                org,
                admin,
                first.id(),
                0,
                Purpose.BODY,
                "bad.svg",
                "image/svg+xml",
                "<svg/>".getBytes()));
  }

  @Test
  void oldVersionAndCopiedDraftKeepAttachmentsAfterSourceEditIsDiscarded() {
    var d = questions.create(org, admin, space, null, Type.SINGLE, key());
    var f = questions.upload(org, admin, d.id(), 0, Purpose.BODY, "q.png", "image/png", png());
    questions.save(org, admin, d.id(), 0, withFile(single(), Purpose.BODY, f.id()));
    var c = questions.complete(org, admin, d.id(), 1);
    var edit = questions.edit(org, admin, space, c.refId(), 1, key());
    questions.discard(org, admin, edit.id(), 0);
    assertArrayEquals(
        png(),
        questions
            .versionFile(org, admin, space, c.refId(), c.versionId(), f.id(), false, false)
            .fileData());
    var copy = questions.copy(org, admin, space, c.refId(), c.versionId(), space, null, key());
    questions.discard(org, admin, copy.id(), 0);
    assertNotNull(qdb.attachment(org, f.id()).fileData());
  }

  @Test
  void compositeProjectionRecursivelyRemovesChildAnswers() throws Exception {
    var child = json.valueToTree(single());
    ObjectNode composite = json.createObjectNode();
    composite.put("type", "COMPOSITE").put("title", "材料题");
    var b = composite.putObject("body");
    b.put("text", "阅读材料");
    b.putArray("children").addObject().put("id", "child-1").set("content", child);
    var d = saved(json.convertValue(composite, QuestionContent.class));
    var c = questions.complete(org, admin, d.id(), 1);
    String text =
        json.writeValueAsString(questions.read(org, admin, space, c.refId(), null, false));
    assertFalse(text.contains("SECRET-EXPLANATION"));
    assertFalse(text.contains("solution"));
    assertTrue(
        questions
                .maintenance(org, admin, space, c.refId(), null)
                .content()
                .body()
                .children()
                .getFirst()
                .content()
                .solution()
            != null);
  }

  @Test
  void httpRejectsScoreFieldsHtmlAndOversizedAttachment() throws Exception {
    var d = questions.create(org, admin, space, null, Type.TEXT, key());
    String prefix = "/api/organizations/" + org + "/question-drafts/" + d.id();
    String auth = db.account(admin).loginKey();
    mvc.perform(
            put(prefix)
                .with(httpBasic(auth, "test-password-123"))
                .contentType("application/json")
                .content("{\"revision\":0,\"content\":{\"type\":\"TEXT\",\"score\":5}}"))
        .andExpect(status().isBadRequest());
    assertEquals(0, qdb.draft(org, d.id()).revision());
    QuestionContent html =
        parse("{\"type\":\"TEXT\",\"title\":\"HTML\",\"body\":{\"text\":\"<script>x</script>\"}}");
    assertThrows(DomainException.class, () -> questions.save(org, admin, d.id(), 0, html));
    assertThrows(
        DomainException.class,
        () ->
            questions.upload(
                org, admin, d.id(), 0, Purpose.BODY, "large.png", "image/png", new byte[1048577]));
    mvc.perform(
            multipart(prefix + "/attachments")
                .file(new MockMultipartFile("file", "q.png", "image/png", png()))
                .param("revision", "0")
                .param("purpose", "BODY")
                .with(httpBasic(auth, "test-password-123")))
        .andExpect(status().isOk());
    mvc.perform(get(prefix + "/attachments").with(httpBasic(auth, "test-password-123")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].fileName").value("q.png"))
        .andExpect(jsonPath("$[0].purpose").value("BODY"))
        .andExpect(jsonPath("$[0].fileData").doesNotExist());
    var anotherEditor = person(2, true);
    mvc.perform(
            get(prefix + "/attachments")
                .with(
                    httpBasic(db.account(anotherEditor.account()).loginKey(), "test-password-123")))
        .andExpect(status().isNotFound());
  }

  @Test
  void invalidCompletionLeavesDraftEditableAndNoOrphanVersion() {
    var d = questions.create(org, admin, space, null, Type.SINGLE, key());
    assertThrows(DomainException.class, () -> questions.complete(org, admin, d.id(), 0));
    assertNull(qdb.head(org, d.questionId()).latestVersionId());
    questions.save(org, admin, d.id(), 0, single());
    assertNotNull(questions.complete(org, admin, d.id(), 1).versionId());
  }

  @Test
  void removedTargetDirectoryCanBeReplaced() {
    var dir = spaces.createDirectory(org, admin, space, null, "旧目录");
    var d = questions.create(org, admin, space, dir.id(), Type.SINGLE, key());
    spaces.deleteDirectory(org, admin, space, dir.id(), 0);
    questions.save(org, admin, d.id(), 0, single());
    assertThrows(DomainException.class, () -> questions.complete(org, admin, d.id(), 1));
    questions.retarget(org, admin, d.id(), 1, space, null);
    assertNotNull(questions.complete(org, admin, d.id(), 2).versionId());
  }

  @Test
  void alternateAuthorizedReferenceCanRecoverAnEditAfterOriginalRemoval() {
    var c = finished();
    String other = orgs.createSpace(org, admin, manager, "备用入口");
    var ref = spaces.attach(org, admin, other, c.refId(), null);
    var d = questions.edit(org, admin, space, c.refId(), 1, key());
    spaces.removeRef(org, admin, space, c.refId());
    Person writer = person(2, true);
    orgs.configureSpace(org, admin, manager, writer.role(), other, 2);
    var maintenance = questions.maintenance(org, writer.account(), other, ref.id(), null);
    assertEquals(d.id(), maintenance.activeDraftId());
    assertEquals(d.revision(), maintenance.activeDraftRevision());
    var taken = questions.takeover(org, writer.account(), d.id(), 0, "通过合法入口恢复", other, ref.id());
    assertEquals(ref.id(), taken.sourceRefId());
    var result = questions.complete(org, writer.account(), d.id(), taken.revision());
    assertEquals(ref.id(), result.refId());
    assertEquals(
        2, questions.versions(org, writer.account(), other, ref.id(), false, 0, 20).size());
  }

  @Test
  void concurrentCompletionProducesOneVersionAndSameReceipt() throws Exception {
    var d = saved(single());
    var gate = new java.util.concurrent.CountDownLatch(1);
    try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      var a =
          pool.submit(
              () -> {
                gate.await();
                return questions.complete(org, admin, d.id(), 1);
              });
      var b =
          pool.submit(
              () -> {
                gate.await();
                return questions.complete(org, admin, d.id(), 1);
              });
      gate.countDown();
      assertEquals(a.get(), b.get());
    }
    assertEquals(1, qdb.versions(org, d.questionId(), 0, 20).size());
    var v = qdb.version(org, d.questionId(), qdb.head(org, d.questionId()).latestVersionId());
    assertEquals(
        QuestionService.hash(
            (v.bodyJson() + "\n" + v.answersJson())
                .getBytes(java.nio.charset.StandardCharsets.UTF_8)),
        v.contentHash());
  }

  @Test
  void httpRejectsStringBooleanAndNumericEnum() throws Exception {
    var d = questions.create(org, admin, space, null, Type.TEXT, key());
    String url = "/api/organizations/" + org + "/question-drafts/" + d.id();
    mvc.perform(
            put(url)
                .with(httpBasic(db.account(admin).loginKey(), "test-password-123"))
                .contentType("application/json")
                .content(
                    "{\"revision\":0,\"content\":{\"type\":\"BOOLEAN\",\"body\":{\"text\":\"判断\"},\"solution\":{\"value\":\"true\"}}}"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            put(url)
                .with(httpBasic(db.account(admin).loginKey(), "test-password-123"))
                .contentType("application/json")
                .content("{\"revision\":0,\"content\":{\"type\":0}}"))
        .andExpect(status().isBadRequest());
    assertEquals(0, qdb.draft(org, d.id()).revision());
  }

  @Test
  void multiSpaceSearchDeduplicatesAndNeverBorrowsOtherSpaceAuthority() {
    var c = finished();
    String other = orgs.createSpace(org, admin, manager, "第二题库");
    spaces.attach(org, admin, other, c.refId(), null);
    assertEquals(
        1,
        questions
            .multiBank(org, admin, List.of(space, other), filter(null, null, null, null, null))
            .items()
            .size());
    var d = questions.create(org, admin, other, null, Type.SINGLE, key());
    questions.save(org, admin, d.id(), 0, single());
    questions.complete(org, admin, d.id(), 1);
    assertEquals(
        2,
        questions
            .multiBank(org, admin, List.of(space, other), filter(null, null, null, null, null))
            .items()
            .size());
    Person reader = person(1, false);
    assertThrows(
        DomainException.class,
        () ->
            questions.multiBank(
                org,
                reader.account(),
                List.of(space, other),
                filter(null, null, null, null, null)));
    assertEquals(
        1,
        questions
            .multiBank(org, reader.account(), List.of(space), filter(null, null, null, null, null))
            .items()
            .size());
  }
}
