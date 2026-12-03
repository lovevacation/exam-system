package com.lazy.examsystem;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.*;
import com.lazy.examsystem.common.*;
import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.organization.service.OrganizationService;
import com.lazy.examsystem.paper.model.PaperModel.*;
import com.lazy.examsystem.paper.model.PaperSnapshotModel.*;
import com.lazy.examsystem.paper.service.PaperService;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.Rows.*;
import com.lazy.examsystem.question.model.QuestionContent;
import com.lazy.examsystem.question.model.QuestionContent.*;
import com.lazy.examsystem.question.persistence.QuestionMapper;
import com.lazy.examsystem.question.service.QuestionService;
import com.lazy.examsystem.question.service.QuestionService.Completed;
import com.lazy.examsystem.space.service.SpaceService;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:papersnap;DB_CLOSE_DELAY=-1",
      "exam.bootstrap.login=",
      "exam.bootstrap.password="
    })
@AutoConfigureMockMvc
class PaperSnapshotIntegrationTest {
  @Autowired PaperService papers;
  @Autowired QuestionService questions;
  @Autowired OrganizationService orgs;
  @Autowired OrgMapper db;
  @Autowired QuestionMapper qdb;
  @Autowired SpaceService spaces;
  @Autowired ObjectMapper json;
  @Autowired PasswordEncoder encoder;
  @Autowired JdbcTemplate sql;
  @Autowired MockMvc mvc;
  String platform, admin, org, root, manager, space;

  String id() {
    return UUID.randomUUID().toString();
  }

  @BeforeEach
  void setup() {
    platform = id();
    db.insertAccount(
        new Account(platform, platform, encoder.encode("test-password-123"), true, true));
    admin = orgs.createAccount(platform, id(), "test-password-123");
    var o = orgs.create(platform, "快照测试", admin);
    org = o.id();
    root = o.rootNodeId();
    manager = db.roles(org).getFirst().id();
    space = orgs.createSpace(org, admin, manager, "来源");
  }

  QuestionContent questionContent(String title) {
    try {
      return json.readValue(
          "{\"type\":\"SINGLE\",\"title\":\""
              + title
              + "\",\"body\":{\"text\":\"原始题干\",\"options\":[{\"id\":\"a\",\"text\":\"甲\"},{\"id\":\"b\",\"text\":\"乙\"}]},\"solution\":{\"optionId\":\"a\"},\"analysis\":\"PRIVATE-ANSWER\"}",
          QuestionContent.class);
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }

  Completed question(String target, String title) {
    var d = questions.create(org, admin, target, null, Type.SINGLE, id());
    questions.save(org, admin, d.id(), 0, questionContent(title));
    return questions.complete(org, admin, d.id(), 1);
  }

  Structure layout(int count) {
    return new Structure(
        List.of(),
        List.of(
            new Section(
                "s",
                "章节",
                List.of(
                    new Group(
                        "g",
                        Type.SINGLE,
                        count,
                        new BigDecimal("5.00"),
                        null,
                        null,
                        null,
                        null)))));
  }

  Submission submission(Completed q) {
    return new Submission(
        "整卷",
        layout(1),
        List.of(
            new SubmittedItem(
                "g:1",
                q.questionId(),
                q.versionId(),
                space,
                q.refId(),
                questions.maintenance(org, admin, space, q.refId(), q.versionId()).content())));
  }

  PaperService.View blank() {
    return papers.create(org, admin, "编辑框架", id());
  }

  long count() {
    return sql.queryForObject(
        "SELECT COUNT(*) FROM paper_snapshot WHERE org_id=?", Long.class, org);
  }

  void deleteVersion(Completed q) {
    sql.update(
        "UPDATE question SET latest_version_id=NULL WHERE org_id=? AND latest_version_id=?",
        org,
        q.versionId());
    sql.update(
        "DELETE FROM version_attachment WHERE org_id=? AND version_id=?", org, q.versionId());
    sql.update("DELETE FROM question_version WHERE org_id=? AND id=?", org, q.versionId());
  }

  @Test
  void wholeHttpSubmissionStoresSourcesAndActualContentWithoutTouchingOriginal() throws Exception {
    var q = question(space, "原题");
    var input = submission(q);
    var edited =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            json.valueToTree(input.items().getFirst().content());
    ((com.fasterxml.jackson.databind.node.ObjectNode) edited.get("body")).put("text", "卷内修改题干");
    ((com.fasterxml.jackson.databind.node.ObjectNode) edited.get("solution")).put("optionId", "b");
    var content = json.convertValue(edited, QuestionContent.class);
    var snapshot =
        new Submission(
            "整卷",
            layout(1),
            List.of(
                new SubmittedItem(
                    "g:1", q.questionId(), q.versionId(), space, q.refId(), content)));
    var p = blank();
    String body = json.writeValueAsString(Map.of("revision", 0, "snapshot", snapshot));
    var response =
        mvc.perform(
                post("/api/organizations/" + org + "/papers/" + p.id() + "/snapshots")
                    .with(httpBasic(db.account(admin).loginKey(), "test-password-123"))
                    .contentType("application/json")
                    .content(body))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.body.items[0].source.versionId").value(q.versionId()))
            .andExpect(jsonPath("$.body.items[0].content.body.text").value("卷内修改题干"))
            .andExpect(jsonPath("$.body.items[0].locallyEdited").value(true))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertFalse(response.contains("PRIVATE-ANSWER"));
    assertFalse(response.contains("solution"));
    String saved = json.readTree(response).get("id").asText();
    assertEquals(
        "b", papers.snapshotAnswer(org, admin, p.id(), saved, "g:1").solution().optionId());
    assertEquals(
        "a",
        questions.maintenance(org, admin, space, q.refId(), null).content().solution().optionId());
  }

  @Test
  void cachedClientContentCannotBypassRevokedSource() {
    var q = question(space, "缓存");
    var input = submission(q);
    var p = blank();
    orgs.configureSpace(org, admin, manager, manager, space, 0);
    assertThrows(DomainException.class, () -> papers.submitSnapshot(org, admin, p.id(), 0, input));
    assertEquals(0, count());
    assertEquals("DRAFT", papers.read(org, admin, p.id()).state());
  }

  @Test
  void deletedOriginalVersionRejectsCachedSubmission() {
    var q = question(space, "已删");
    var input = submission(q);
    var p = blank();
    deleteVersion(q);
    assertThrows(DomainException.class, () -> papers.submitSnapshot(org, admin, p.id(), 0, input));
    assertEquals(0, count());
  }

  @Test
  void sourceLossAfterSaveDoesNotDestroySnapshotButNewSaveStillFails() {
    var q = question(space, "来源");
    var p = blank();
    var snapshot = papers.submitSnapshot(org, admin, p.id(), 0, submission(q));
    orgs.configureSpace(org, admin, manager, manager, space, 0);
    assertEquals(
        "原始题干",
        papers
            .snapshot(org, admin, p.id(), snapshot.id())
            .body()
            .items()
            .getFirst()
            .content()
            .body()
            .text());
    assertNotNull(papers.read(org, admin, p.id()).items().getFirst().content());
    assertEquals("a", papers.referenceAnswer(org, admin, p.id(), "g:1").solution().optionId());
    assertThrows(
        DomainException.class, () -> papers.source(org, admin, p.id(), snapshot.id(), "g:1"));
    var draft = papers.reopen(org, admin, p.id(), 1);
    assertNotNull(draft.items().getFirst().content());
    assertThrows(
        DomainException.class, () -> papers.complete(org, admin, p.id(), draft.revision()));
    assertEquals(1, count());
    assertEquals("DRAFT", papers.read(org, admin, p.id()).state());
  }

  @Test
  void snapshotFilesHaveIndependentRetentionWhenOriginalVersionIsDeleted() {
    var draft = questions.create(org, admin, space, null, Type.SINGLE, id());
    byte[] bytes = "%PDF-1.4\nanswer".getBytes();
    var file =
        questions.upload(
            org, admin, draft.id(), 0, Purpose.ANSWER, "answer.pdf", "application/pdf", bytes);
    var n =
        (com.fasterxml.jackson.databind.node.ObjectNode) json.valueToTree(questionContent("附件题"));
    ((com.fasterxml.jackson.databind.node.ObjectNode) n.get("solution"))
        .putArray("attachments")
        .add(file.id());
    questions.save(org, admin, draft.id(), 0, json.convertValue(n, QuestionContent.class));
    var q = questions.complete(org, admin, draft.id(), 1);
    var p = blank();
    var snapshot = papers.submitSnapshot(org, admin, p.id(), 0, submission(q));
    var edit = questions.edit(org, admin, space, q.refId(), 1, id());
    deleteVersion(q);
    questions.discard(org, admin, edit.id(), 0);
    assertNotNull(qdb.attachment(org, file.id()).fileData());
    assertArrayEquals(
        bytes,
        papers.snapshotFile(org, admin, p.id(), snapshot.id(), "g:1", file.id(), true).fileData());
    assertThrows(
        DomainException.class,
        () -> papers.snapshotFile(org, admin, p.id(), snapshot.id(), "g:1", file.id(), false));
    assertEquals(
        "a", papers.snapshotAnswer(org, admin, p.id(), snapshot.id(), "g:1").solution().optionId());
  }

  @Test
  void laterSourceVersionDoesNotInvalidateExplicitOldVersionSubmission() {
    var q = question(space, "旧版");
    var input = submission(q);
    var edit = questions.edit(org, admin, space, q.refId(), 1, id());
    questions.save(org, admin, edit.id(), 0, questionContent("新版"));
    questions.complete(org, admin, edit.id(), 1);
    var p = blank();
    var snapshot = papers.submitSnapshot(org, admin, p.id(), 0, input);
    assertEquals(q.versionId(), snapshot.body().items().getFirst().source().versionId());
    assertEquals("旧版", snapshot.body().items().getFirst().content().title());
  }

  @Test
  void reopeningAndResavingCreatesNewSnapshotAndPreservesLocalEdits() {
    var q = question(space, "原题");
    var input = submission(q);
    var n =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            json.valueToTree(input.items().getFirst().content());
    ((com.fasterxml.jackson.databind.node.ObjectNode) n.get("body")).put("text", "试卷自身文本");
    input =
        new Submission(
            "第一版",
            layout(1),
            List.of(
                new SubmittedItem(
                    "g:1",
                    q.questionId(),
                    q.versionId(),
                    space,
                    q.refId(),
                    json.convertValue(n, QuestionContent.class))));
    var p = blank();
    var first = papers.submitSnapshot(org, admin, p.id(), 0, input);
    var draft = papers.reopen(org, admin, p.id(), 1);
    assertEquals("试卷自身文本", draft.items().getFirst().content().body().text());
    draft = papers.update(org, admin, p.id(), draft.revision(), "第二版", layout(1), false);
    var second = papers.complete(org, admin, p.id(), draft.revision());
    assertNotEquals(first.id(), second.latestSnapshotId());
    assertEquals(2, papers.snapshotList(org, admin, p.id(), 0, 20).size());
    assertEquals("第一版", papers.snapshot(org, admin, p.id(), first.id()).title());
    assertEquals(
        "试卷自身文本",
        papers
            .snapshot(org, admin, p.id(), second.latestSnapshotId())
            .body()
            .items()
            .getFirst()
            .content()
            .body()
            .text());
  }

  @Test
  void repeatedWholeSubmissionIsIdempotentAndDifferentPayloadConflicts() {
    var q = question(space, "幂等");
    var p = blank();
    var input = submission(q);
    var first = papers.submitSnapshot(org, admin, p.id(), 0, input);
    assertEquals(first.id(), papers.submitSnapshot(org, admin, p.id(), 0, input).id());
    assertThrows(
        DomainException.class,
        () ->
            papers.submitSnapshot(
                org, admin, p.id(), 0, new Submission("不同", input.structure(), input.items())));
    assertEquals(1, count());
  }

  @Test
  void twoConcurrentIdenticalSubmissionsProduceOneSnapshot() throws Exception {
    var q = question(space, "并发");
    var p = blank();
    var input = submission(q);
    var gate = new java.util.concurrent.CountDownLatch(1);
    try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      var a =
          pool.submit(
              () -> {
                gate.await();
                return papers.submitSnapshot(org, admin, p.id(), 0, input).id();
              });
      var b =
          pool.submit(
              () -> {
                gate.await();
                return papers.submitSnapshot(org, admin, p.id(), 0, input).id();
              });
      gate.countDown();
      assertEquals(a.get(), b.get());
    }
    assertEquals(1, count());
  }

  @Test
  void invalidSecondSourceRollsBackEntireSnapshot() {
    var one = question(space, "第一题");
    String other = orgs.createSpace(org, admin, manager, "第二来源");
    var two = question(other, "第二题");
    var first = questions.maintenance(org, admin, space, one.refId(), null).content();
    var second = questions.maintenance(org, admin, other, two.refId(), null).content();
    var input =
        new Submission(
            "整卷",
            layout(2),
            List.of(
                new SubmittedItem(
                    "g:1", one.questionId(), one.versionId(), space, one.refId(), first),
                new SubmittedItem(
                    "g:2", two.questionId(), two.versionId(), other, two.refId(), second)));
    var p = blank();
    orgs.configureSpace(org, admin, manager, manager, other, 0);
    assertThrows(DomainException.class, () -> papers.submitSnapshot(org, admin, p.id(), 0, input));
    assertEquals(0, count());
    assertEquals(
        0,
        sql.queryForObject(
            "SELECT COUNT(*) FROM resource WHERE org_id=? AND type='SNAPSHOT'",
            Integer.class,
            org));
    assertEquals(0, papers.read(org, admin, p.id()).revision());
  }

  @Test
  void snapshotCannotBeReadThroughWrongPaperAndOldOwnerLosesAccessAfterTransfer() {
    var q = question(space, "转交");
    var p = blank();
    var snap = papers.submitSnapshot(org, admin, p.id(), 0, submission(q));
    var another = blank();
    assertThrows(DomainException.class, () -> papers.snapshot(org, admin, another.id(), snap.id()));
    String account = orgs.createAccount(platform, id(), "test-password-123");
    var person = orgs.addMember(org, admin, manager, account, "接收人");
    String role = orgs.addRole(org, admin, manager, root, null, "组卷人").id();
    orgs.configure(org, admin, manager, role, Capability.PAPER_ASSEMBLE, true);
    orgs.appointment(org, admin, manager, role, person.id(), true);
    papers.transfer(org, admin, p.id(), 1, person.id());
    assertThrows(DomainException.class, () -> papers.snapshot(org, admin, p.id(), snap.id()));
    assertNotNull(papers.snapshot(org, account, p.id(), snap.id()).body());
    assertThrows(
        DomainException.class, () -> papers.source(org, account, p.id(), snap.id(), "g:1"));
  }

  @Test
  void completeFrameworkNowMaterializesIndependentWholeSnapshot() {
    var q = question(space, "框架");
    var p = blank();
    p = papers.update(org, admin, p.id(), 0, "结构", layout(1), false);
    p = papers.manual(org, admin, p.id(), 1, "g:1", space, q.refId(), q.versionId(), true);
    p = papers.complete(org, admin, p.id(), 2);
    assertNotNull(p.latestSnapshotId());
    var saved = papers.snapshot(org, admin, p.id(), p.latestSnapshotId());
    assertEquals("原始题干", saved.body().items().getFirst().content().body().text());
    assertEquals(q.questionId(), saved.body().items().getFirst().source().questionId());
    assertEquals(
        p.latestSnapshotId(), saved.body().items().getFirst().source().contentSnapshotId());
  }

  @Test
  void privateSnapshotCannotBeSavedFromForgedQuestionVersion() {
    var q = question(space, "甲");
    var other = question(space, "乙");
    var p = blank();
    var input = submission(q);
    var forged =
        new Submission(
            "伪造",
            layout(1),
            List.of(
                new SubmittedItem(
                    "g:1",
                    q.questionId(),
                    other.versionId(),
                    space,
                    q.refId(),
                    input.items().getFirst().content())));
    assertThrows(DomainException.class, () -> papers.submitSnapshot(org, admin, p.id(), 0, forged));
    assertEquals(0, count());
  }

  @Test
  void lossOfAssemblerQualificationRejectsSubmissionEvenWithFullContent() {
    var q = question(space, "资格");
    var p = blank();
    var input = submission(q);
    orgs.configure(org, admin, manager, manager, Capability.PAPER_ASSEMBLE, false);
    assertThrows(DomainException.class, () -> papers.submitSnapshot(org, admin, p.id(), 0, input));
    assertEquals(0, count());
  }

  @Test
  void editorCanLoadWholePacketAndSubmitItInOneHttpRequest() throws Exception {
    var q = question(space, "浏览器包");
    var p = blank();
    p = papers.update(org, admin, p.id(), 0, "框架", layout(1), false);
    p = papers.manual(org, admin, p.id(), 1, "g:1", space, q.refId(), q.versionId(), true);
    String url = "/api/organizations/" + org + "/papers/" + p.id();
    String packet =
        mvc.perform(
                get(url + "/snapshot-draft")
                    .with(httpBasic(db.account(admin).loginKey(), "test-password-123")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.snapshot.items[0].questionId").value(q.questionId()))
            .andExpect(jsonPath("$.snapshot.items[0].content.solution.optionId").value("a"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    mvc.perform(
            post(url + "/snapshots")
                .with(httpBasic(db.account(admin).loginKey(), "test-password-123"))
                .contentType("application/json")
                .content(packet))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.snapshotNo").value(1));
    assertEquals(1, count());
  }

  @Test
  void wholePayloadCannotImportAnUnrelatedAttachment() {
    var q = question(space, "来源甲");
    var other = questions.create(org, admin, space, null, Type.SINGLE, id());
    var file =
        questions.upload(
            org,
            admin,
            other.id(),
            0,
            Purpose.ANSWER,
            "private.pdf",
            "application/pdf",
            "%PDF-1.4\nsecret".getBytes());
    var input = submission(q);
    var tree =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            json.valueToTree(input.items().getFirst().content());
    ((com.fasterxml.jackson.databind.node.ObjectNode) tree.get("solution"))
        .putArray("attachments")
        .add(file.id());
    var wrong =
        new Submission(
            "整卷",
            layout(1),
            List.of(
                new SubmittedItem(
                    "g:1",
                    q.questionId(),
                    q.versionId(),
                    space,
                    q.refId(),
                    json.convertValue(tree, QuestionContent.class))));
    var p = blank();
    assertThrows(DomainException.class, () -> papers.submitSnapshot(org, admin, p.id(), 0, wrong));
    assertEquals(0, count());
  }
}
