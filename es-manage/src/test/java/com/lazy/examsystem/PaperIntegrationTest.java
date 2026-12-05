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
import com.lazy.examsystem.paper.persistence.PaperMapper;
import com.lazy.examsystem.paper.service.PaperService;
import com.lazy.examsystem.paper.service.PaperService.*;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.Rows.*;
import com.lazy.examsystem.persistence.SpaceRows.*;
import com.lazy.examsystem.question.model.QuestionContent;
import com.lazy.examsystem.question.model.QuestionContent.*;
import com.lazy.examsystem.question.service.QuestionService;
import com.lazy.examsystem.question.service.QuestionService.Completed;
import com.lazy.examsystem.space.service.SpaceService;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:papers;DB_CLOSE_DELAY=-1",
      "exam.bootstrap.login=",
      "exam.bootstrap.password=",
      "exam.papers.max-candidates=3"
    })
@AutoConfigureMockMvc
@org.springframework.context.annotation.Import(ExtraQuestionStrategies.class)
class PaperIntegrationTest {
  @Autowired PaperService papers;
  @Autowired QuestionService questions;
  @Autowired OrganizationService orgs;
  @Autowired SpaceService spaces;
  @Autowired OrgMapper db;
  @Autowired SpaceMapper refs;
  @Autowired PaperMapper paperDb;
  @Autowired PasswordEncoder encoder;
  @Autowired ObjectMapper json;
  @Autowired MockMvc mvc;
  String platform, admin, org, root, manager, space;

  @BeforeEach
  void setup() {
    platform = key();
    db.insertAccount(
        new Account(platform, platform, encoder.encode("test-password-123"), true, true));
    admin = orgs.createAccount(platform, key(), "test-password-123");
    var o = orgs.create(platform, "组卷测试", admin);
    org = o.id();
    root = o.rootNodeId();
    manager = db.roles(org).getFirst().id();
    space = orgs.createSpace(org, admin, manager, "题源");
  }

  String key() {
    return UUID.randomUUID().toString();
  }

  QuestionContent content(String type, String title, List<String> tags) {
    try {
      String base =
          switch (type) {
            case "TEXT" ->
                "{\"type\":\"TEXT\",\"body\":{\"text\":\"论述题\"},\"solution\":{\"text\":\"SECRET-KEY\"}}";
            case "FILL" ->
                "{\"type\":\"FILL\",\"body\":{\"text\":\"三个空\",\"blanks\":[\"a\",\"b\",\"c\"]},\"solution\":{\"blanks\":{\"a\":{\"accepted\":[\"A\"]},\"b\":{\"accepted\":[\"B\"]},\"c\":{\"accepted\":[\"C\"]}}}}";
            default ->
                "{\"type\":\"SINGLE\",\"body\":{\"text\":\"选择\",\"options\":[{\"id\":\"a\",\"text\":\"A\"},{\"id\":\"b\",\"text\":\"B\"}]},\"solution\":{\"optionId\":\"a\"},\"analysis\":\"SECRET-KEY\"}";
          };
      var node = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(base);
      node.put("title", title);
      node.set("tags", json.valueToTree(tags));
      return json.treeToValue(node, QuestionContent.class);
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }

  Completed question(String target, String type, String title, String... tags) {
    var c = content(type, title, List.of(tags));
    var d = questions.create(org, admin, target, null, c.type(), key());
    questions.save(org, admin, d.id(), 0, c);
    return questions.complete(org, admin, d.id(), 1);
  }

  Group group(String id, Type type, int count, String score, String... tags) {
    return new Group(id, type, count, new BigDecimal(score), null, List.of(tags), null, null);
  }

  Structure layout(List<Source> sources, Group... groups) {
    return new Structure(sources, List.of(new Section("section", "章节", List.of(groups))));
  }

  Source source(String space, String weight) {
    return new Source(space, null, new BigDecimal(weight));
  }

  View paper(Structure structure) {
    var p = papers.create(org, admin, "试卷", key());
    return papers.update(org, admin, p.id(), 0, "试卷", structure, false);
  }

  record Person(String account, String member, String role) {}

  Person person(boolean assembler, int level) {
    String a = orgs.createAccount(platform, key(), "test-password-123");
    String m = orgs.addMember(org, admin, manager, a, "组卷人").id();
    String r = orgs.addRole(org, admin, manager, root, null, "业务身份").id();
    if (assembler) orgs.configure(org, admin, manager, r, Capability.PAPER_ASSEMBLE, true);
    orgs.configureSpace(org, admin, manager, r, space, level);
    orgs.appointment(org, admin, manager, r, m, true);
    return new Person(a, m, r);
  }

  @Test
  void manualStructureAndCompletionPinsVersion() {
    var q = question(space, "SINGLE", "原版");
    var p = paper(layout(List.of(), group("g", Type.SINGLE, 1, "5")));
    p =
        papers.manual(
            org, admin, p.id(), p.revision(), "g:1", space, q.refId(), q.versionId(), true);
    assertEquals(Origin.MANUAL, p.selections().get("g:1").origin());
    assertTrue(p.selections().get("g:1").locked());
    p = papers.complete(org, admin, p.id(), p.revision());
    assertEquals("COMPLETED", p.state());
    assertEquals(0, p.maxScore().compareTo(new BigDecimal("5")));
    var d = questions.edit(org, admin, space, q.refId(), 1, key());
    questions.save(org, admin, d.id(), 0, content("SINGLE", "新版", List.of()));
    questions.complete(org, admin, d.id(), 1);
    assertEquals("原版", papers.read(org, admin, p.id()).items().getFirst().content().title());
  }

  @Test
  void automaticFillCompletesExistingStructureWithoutDuplicates() {
    question(space, "SINGLE", "甲");
    question(space, "SINGLE", "乙");
    var p = paper(layout(List.of(source(space, "1")), group("g", Type.SINGLE, 2, "0.10")));
    var before = papers.preview(org, admin, p.id(), p.revision(), FillMode.EMPTY, 11L);
    assertTrue(before.feasible());
    assertEquals(p.revision(), papers.read(org, admin, p.id()).revision());
    p = papers.fill(org, admin, p.id(), p.revision(), FillMode.EMPTY, 11L, before.poolDigest());
    assertEquals(
        2,
        new HashSet<>(p.selections().values().stream().map(Selection::questionId).toList()).size());
    assertEquals(
        new BigDecimal("0.20"), papers.complete(org, admin, p.id(), p.revision()).maxScore());
  }

  @Test
  void emptyFillKeepsManualAndRerollKeepsLockedItems() {
    var q = question(space, "SINGLE", "固定");
    question(space, "SINGLE", "随机甲");
    question(space, "SINGLE", "随机乙");
    var p = paper(layout(List.of(source(space, "1")), group("g", Type.SINGLE, 2, "2")));
    p =
        papers.manual(
            org, admin, p.id(), p.revision(), "g:1", space, q.refId(), q.versionId(), true);
    p = papers.fill(org, admin, p.id(), p.revision(), FillMode.EMPTY, 19L, null);
    assertEquals(q.questionId(), p.selections().get("g:1").questionId());
    long fullRevision = p.revision();
    p = papers.fill(org, admin, p.id(), p.revision(), FillMode.EMPTY, 20L, null);
    assertEquals(fullRevision, p.revision());
    p = papers.fill(org, admin, p.id(), p.revision(), FillMode.REPLACE_UNLOCKED, 20L, null);
    assertEquals(q.questionId(), p.selections().get("g:1").questionId());
    assertEquals(Origin.MANUAL, p.selections().get("g:1").origin());
  }

  @Test
  void overlappingRulesFindCompleteMatchingEvenWhenGreedyCouldFail() {
    var rare = question(space, "SINGLE", "稀有", "rare");
    var broad = question(space, "SINGLE", "普通");
    var p =
        paper(
            layout(
                List.of(source(space, "1")),
                group("wide", Type.SINGLE, 1, "1"),
                group("narrow", Type.SINGLE, 1, "1", "rare")));
    p = papers.fill(org, admin, p.id(), p.revision(), FillMode.EMPTY, 1L, null);
    assertEquals(rare.questionId(), p.selections().get("narrow:1").questionId());
    assertEquals(broad.questionId(), p.selections().get("wide:1").questionId());
  }

  @Test
  void impossibleFillDoesNotWritePartialPaperOrAudit() {
    question(space, "SINGLE", "仅一题");
    var p = paper(layout(List.of(source(space, "1")), group("g", Type.SINGLE, 2, "1")));
    assertFalse(papers.preview(org, admin, p.id(), p.revision(), FillMode.EMPTY, 1L).feasible());
    int audit = db.audits(org).size();
    View initial = p;
    assertThrows(
        DomainException.class,
        () -> papers.fill(org, admin, initial.id(), initial.revision(), FillMode.EMPTY, 1L, null));
    assertEquals(initial.revision(), papers.read(org, admin, p.id()).revision());
    assertTrue(papers.read(org, admin, p.id()).selections().isEmpty());
    assertEquals(audit, db.audits(org).size());
  }

  @Test
  void sharedQuestionUsesMaximumWeightOnceAndZeroExcludesSource() {
    var q = question(space, "SINGLE", "共享");
    String other = orgs.createSpace(org, admin, manager, "高权重");
    var ref = spaces.attach(org, admin, other, q.refId(), null);
    var p =
        paper(
            layout(
                List.of(source(space, "1"), source(other, "9")), group("g", Type.SINGLE, 1, "3")));
    assertEquals(
        1, papers.preview(org, admin, p.id(), p.revision(), FillMode.EMPTY, 9L).uniqueCandidates());
    p = papers.fill(org, admin, p.id(), p.revision(), FillMode.EMPTY, 9L, null);
    assertEquals(ref.id(), p.selections().get("g:1").refId());
    assertEquals(0, p.selections().get("g:1").sourceWeight().compareTo(new BigDecimal("9")));
    var z = paper(layout(List.of(source(space, "0")), group("g", Type.SINGLE, 1, "3")));
    assertFalse(papers.preview(org, admin, z.id(), z.revision(), FillMode.EMPTY, 9L).feasible());
  }

  @Test
  void weightsCanChangeWithoutDroppingManualSelections() {
    var q = question(space, "SINGLE", "固定");
    var p = paper(layout(List.of(source(space, "1")), group("g", Type.SINGLE, 1, "5")));
    p =
        papers.manual(
            org, admin, p.id(), p.revision(), "g:1", space, q.refId(), q.versionId(), true);
    p =
        papers.update(
            org,
            admin,
            p.id(),
            p.revision(),
            "调整权重",
            layout(List.of(source(space, "10")), group("g", Type.SINGLE, 1, "5")),
            false);
    assertEquals(q.questionId(), p.selections().get("g:1").questionId());
  }

  @Test
  void manualCanUseReadableSpaceOutsideRandomSources() {
    var q = question(space, "SINGLE", "手工");
    String other = orgs.createSpace(org, admin, manager, "随机来源");
    var p = paper(layout(List.of(source(other, "1")), group("g", Type.SINGLE, 1, "1")));
    assertNotNull(
        papers
            .manual(org, admin, p.id(), p.revision(), "g:1", space, q.refId(), q.versionId(), true)
            .selections()
            .get("g:1"));
  }

  @Test
  void structuralChangesRequireExplicitClearAffected() {
    var q = question(space, "SINGLE", "旧题");
    var p = paper(layout(List.of(), group("g", Type.SINGLE, 1, "5")));
    p =
        papers.manual(
            org, admin, p.id(), p.revision(), "g:1", space, q.refId(), q.versionId(), true);
    var current = p;
    assertThrows(
        DomainException.class,
        () ->
            papers.update(
                org,
                admin,
                current.id(),
                current.revision(),
                "改分",
                layout(List.of(), group("g", Type.SINGLE, 1, "6")),
                false));
    p =
        papers.update(
            org,
            admin,
            p.id(),
            p.revision(),
            "改分",
            layout(List.of(), group("g", Type.SINGLE, 1, "6")),
            true);
    assertTrue(p.selections().isEmpty());
  }

  @Test
  void duplicateQuestionWrongTypeAndForeignVersionAreRejected() {
    var one = question(space, "SINGLE", "甲");
    var two = question(space, "SINGLE", "乙");
    var p = paper(layout(List.of(), group("g", Type.SINGLE, 2, "1")));
    p =
        papers.manual(
            org, admin, p.id(), p.revision(), "g:1", space, one.refId(), one.versionId(), true);
    var current = p;
    assertThrows(
        DomainException.class,
        () ->
            papers.manual(
                org,
                admin,
                current.id(),
                current.revision(),
                "g:2",
                space,
                one.refId(),
                one.versionId(),
                true));
    assertThrows(
        DomainException.class,
        () ->
            papers.manual(
                org,
                admin,
                current.id(),
                current.revision(),
                "g:2",
                space,
                one.refId(),
                two.versionId(),
                true));
    var text = question(space, "TEXT", "文本");
    assertThrows(
        DomainException.class,
        () ->
            papers.manual(
                org,
                admin,
                current.id(),
                current.revision(),
                "g:2",
                space,
                text.refId(),
                text.versionId(),
                true));
  }

  @Test
  void revokedSourceKeepsFrameworkButBlocksContentAnswersAndCompletion() {
    var q = question(space, "SINGLE", "题面");
    var p = paper(layout(List.of(), group("g", Type.SINGLE, 1, "1")));
    p =
        papers.manual(
            org, admin, p.id(), p.revision(), "g:1", space, q.refId(), q.versionId(), true);
    orgs.configureSpace(org, admin, manager, manager, space, 0);
    View read = papers.read(org, admin, p.id());
    assertEquals("SOURCE_UNAVAILABLE", read.items().getFirst().issue());
    assertNull(read.items().getFirst().content());
    var current = p;
    assertThrows(
        DomainException.class, () -> papers.referenceAnswer(org, admin, current.id(), "g:1"));
    assertThrows(
        DomainException.class, () -> papers.complete(org, admin, current.id(), current.revision()));
    assertTrue(papers.clear(org, admin, p.id(), p.revision(), "g:1").selections().isEmpty());
  }

  @Test
  void previewDigestDetectsCandidateChanges() {
    var q = question(space, "SINGLE", "甲");
    var p = paper(layout(List.of(source(space, "1")), group("g", Type.SINGLE, 1, "1")));
    var preview = papers.preview(org, admin, p.id(), p.revision(), FillMode.EMPTY, 7L);
    question(space, "SINGLE", "新增");
    assertThrows(
        DomainException.class,
        () ->
            papers.fill(
                org, admin, p.id(), p.revision(), FillMode.EMPTY, 7L, preview.poolDigest()));
  }

  @Test
  void registeredFillStrategyKeepsPreviewAndAppliedSelectionBound() {
    question(space, "SINGLE", "候选题");
    var draft = paper(layout(List.of(source(space, "1")), group("g", Type.SINGLE, 1, "1")));
    var defaultPreview = papers.preview(org, admin, draft.id(), draft.revision(), FillMode.EMPTY, 3L);
    var selected = papers.preview(org, admin, draft.id(), draft.revision(), FillMode.EMPTY, 3L, ExtraQuestionStrategies.ID);
    assertNotEquals(defaultPreview.poolDigest(), selected.poolDigest());
    var mismatch = assertThrows(DomainException.class,
        () -> papers.fill(org, admin, draft.id(), draft.revision(), FillMode.EMPTY, 3L, selected.poolDigest()));
    assertEquals(409, mismatch.status());
    var filled = papers.fill(org, admin, draft.id(), draft.revision(), FillMode.EMPTY, 3L,
        selected.poolDigest(), ExtraQuestionStrategies.ID);
    assertEquals(ExtraQuestionStrategies.ID, filled.lastGeneration().selectionStrategy());
  }

  @Test
  void sameSeedAndSamePoolReproduceSelection() {
    question(space, "SINGLE", "甲");
    question(space, "SINGLE", "乙");
    question(space, "SINGLE", "丙");
    var structure = layout(List.of(source(space, "1")), group("g", Type.SINGLE, 2, "1"));
    var a = paper(structure);
    var b = paper(structure);
    var first = papers.fill(org, admin, a.id(), a.revision(), FillMode.EMPTY, 119L, null);
    var second = papers.fill(org, admin, b.id(), b.revision(), FillMode.EMPTY, 119L, null);
    assertEquals(first.selections(), second.selections());
  }

  @Test
  void exactFillScoresSurviveCompletion() {
    var q = question(space, "FILL", "填空");
    var p = paper(layout(List.of(source(space, "1")), group("g", Type.FILL, 1, "1.00")));
    p = papers.fill(org, admin, p.id(), p.revision(), FillMode.EMPTY, 1L, null);
    assertEquals(new BigDecimal("0.34"), p.selections().get("g:1").gradingPoints().get("blank:a"));
    assertEquals("COMPLETED", papers.complete(org, admin, p.id(), p.revision()).state());
  }

  @Test
  void assemblerWithoutQuestionMaintenanceCanPreviewAnswersOnlyForOwnedSelectedItems() {
    var q = question(space, "SINGLE", "只组卷");
    var person = person(true, 1);
    assertThrows(
        DomainException.class,
        () -> questions.maintenance(org, person.account(), space, q.refId(), null));
    var p = papers.create(org, person.account(), "教师试卷", key());
    p =
        papers.update(
            org,
            person.account(),
            p.id(),
            0,
            "教师试卷",
            layout(List.of(), group("g", Type.SINGLE, 1, "1")),
            false);
    p =
        papers.manual(
            org,
            person.account(),
            p.id(),
            p.revision(),
            "g:1",
            space,
            q.refId(),
            q.versionId(),
            true);
    assertEquals(
        "a", papers.referenceAnswer(org, person.account(), p.id(), "g:1").solution().optionId());
    var owned = p;
    assertThrows(DomainException.class, () -> papers.read(org, admin, owned.id()));
    assertThrows(
        DomainException.class,
        () -> papers.referenceAnswer(org, person.account(), owned.id(), "g:2"));
  }

  @Test
  void missingFunctionCrossOrganizationAndTransferAreChecked() {
    var noFunction = person(false, 3);
    assertThrows(
        DomainException.class, () -> papers.create(org, noFunction.account(), "越权", key()));
    var p = paper(layout(List.of(), group("g", Type.TEXT, 1, "1")));
    var receiver = person(true, 0);
    assertEquals(
        List.of(receiver.member()),
        papers.transferCandidates(org, admin, p.id(), "", 20).items().stream()
            .map(PaperService.TransferCandidate::id)
            .toList());
    assertThrows(
        DomainException.class,
        () -> papers.transferCandidates(org, receiver.account(), p.id(), "", 20));
    papers.transfer(org, admin, p.id(), p.revision(), receiver.member());
    assertThrows(DomainException.class, () -> papers.read(org, admin, p.id()));
    assertEquals(receiver.member(), papers.read(org, receiver.account(), p.id()).ownerMemberId());
    String other = orgs.create(platform, "其他机构", admin).id();
    assertThrows(DomainException.class, () -> papers.read(other, admin, p.id()));
  }

  @Test
  void completedPaperNeedsExplicitReopenAndStaleRevisionCannotWrite() {
    var q = question(space, "SINGLE", "题");
    var p = paper(layout(List.of(), group("g", Type.SINGLE, 1, "1")));
    p =
        papers.manual(
            org, admin, p.id(), p.revision(), "g:1", space, q.refId(), q.versionId(), true);
    long before = p.revision();
    p = papers.complete(org, admin, p.id(), before);
    assertEquals(p.revision(), papers.complete(org, admin, p.id(), before).revision());
    var done = p;
    assertThrows(
        DomainException.class, () -> papers.clear(org, admin, done.id(), done.revision(), "g:1"));
    p = papers.reopen(org, admin, p.id(), p.revision());
    assertEquals("DRAFT", p.state());
    var reopened = p;
    assertThrows(
        DomainException.class, () -> papers.clear(org, admin, reopened.id(), before, "g:1"));
  }

  @Test
  void createIdempotencyAndDiscardDoNotResurrectPaper() {
    String key = key();
    var p = papers.create(org, admin, "幂等", key);
    assertEquals(p.id(), papers.create(org, admin, "幂等", key).id());
    assertThrows(DomainException.class, () -> papers.create(org, admin, "不同", key));
    papers.discard(org, admin, p.id(), 0);
    assertThrows(DomainException.class, () -> papers.read(org, admin, p.id()));
    assertThrows(DomainException.class, () -> papers.create(org, admin, "幂等", key));
  }

  @Test
  void httpRejectsUnknownStructureFieldsAndDoesNotExposeAnonymousPaper() throws Exception {
    var p = papers.create(org, admin, "API", key());
    String url = "/api/organizations/" + org + "/papers/" + p.id();
    mvc.perform(get(url)).andExpect(status().isUnauthorized());
    mvc.perform(
            put(url + "/structure")
                .with(httpBasic(db.account(admin).loginKey(), "test-password-123"))
                .contentType("application/json")
                .content("{\"revision\":0,\"title\":\"API\",\"structure\":{\"unknown\":true}}"))
        .andExpect(status().isBadRequest());
    assertEquals(0, papers.read(org, admin, p.id()).revision());
    String valid =
        "{\"revision\":0,\"title\":\"API\",\"structure\":{\"sources\":[{\"spaceId\":\""
            + space
            + "\",\"weight\":\"1.00\"}],\"sections\":[{\"id\":\"s\",\"title\":\"章节\",\"groups\":[{\"id\":\"g\",\"type\":\"TEXT\",\"count\":1,\"maxScore\":\"1.00\"}]}]}}";
    mvc.perform(
            put(url + "/structure")
                .with(httpBasic(db.account(admin).loginKey(), "test-password-123"))
                .contentType("application/json")
                .content(valid))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.revision").value(1));
  }

  @Test
  void explicitlyUnlockedManualItemCanBeReplacedFromRandomSources() {
    var manual = question(space, "SINGLE", "手工题");
    String other = orgs.createSpace(org, admin, manager, "随机池");
    var random = question(other, "SINGLE", "替换题");
    var p = paper(layout(List.of(source(other, "1")), group("g", Type.SINGLE, 1, "1")));
    p =
        papers.manual(
            org,
            admin,
            p.id(),
            p.revision(),
            "g:1",
            space,
            manual.refId(),
            manual.versionId(),
            true);
    p = papers.itemLock(org, admin, p.id(), p.revision(), "g:1", false);
    p = papers.fill(org, admin, p.id(), p.revision(), FillMode.REPLACE_UNLOCKED, 2L, null);
    assertEquals(random.questionId(), p.selections().get("g:1").questionId());
    assertEquals(Origin.RANDOM, p.selections().get("g:1").origin());
  }

  @Test
  void unavailablePositiveSourceIsRejectedInsteadOfSilentlySkipped() {
    question(space, "SINGLE", "题源");
    var p = paper(layout(List.of(source(space, "1")), group("g", Type.SINGLE, 1, "1")));
    orgs.configureSpace(org, admin, manager, manager, space, 0);
    assertThrows(
        DomainException.class,
        () -> papers.preview(org, admin, p.id(), p.revision(), FillMode.EMPTY, 1L));
    assertTrue(papers.read(org, admin, p.id()).selections().isEmpty());
  }

  @Test
  void actualPaperRelationAllowsAnswerAttachmentButRevocationStopsIt() {
    var draft = questions.create(org, admin, space, null, Type.SINGLE, key());
    byte[] pdf = "%PDF-1.4\nprivate".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    var file =
        questions.upload(
            org, admin, draft.id(), 0, Purpose.ANSWER, "answer.pdf", "application/pdf", pdf);
    var raw =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            json.valueToTree(content("SINGLE", "附件题", List.of()));
    ((com.fasterxml.jackson.databind.node.ObjectNode) raw.get("solution"))
        .putArray("attachments")
        .add(file.id());
    questions.save(org, admin, draft.id(), 0, json.convertValue(raw, QuestionContent.class));
    var q = questions.complete(org, admin, draft.id(), 1);
    var person = person(true, 1);
    var p = papers.create(org, person.account(), "预览附件", key());
    p =
        papers.update(
            org,
            person.account(),
            p.id(),
            0,
            "预览附件",
            layout(List.of(), group("g", Type.SINGLE, 1, "1")),
            false);
    p =
        papers.manual(
            org,
            person.account(),
            p.id(),
            p.revision(),
            "g:1",
            space,
            q.refId(),
            q.versionId(),
            true);
    assertArrayEquals(
        pdf, papers.file(org, person.account(), p.id(), "g:1", file.id(), true).fileData());
    View current = p;
    assertThrows(
        DomainException.class,
        () -> papers.file(org, person.account(), current.id(), "g:1", file.id(), false));
    orgs.configureSpace(org, admin, manager, person.role(), space, 0);
    assertThrows(
        DomainException.class,
        () -> papers.file(org, person.account(), current.id(), "g:1", file.id(), true));
  }

  @Test
  void zeroTotalCannotComplete() {
    var q = question(space, "TEXT", "零分");
    var p = paper(layout(List.of(), group("g", Type.TEXT, 1, "0")));
    p =
        papers.manual(
            org, admin, p.id(), p.revision(), "g:1", space, q.refId(), q.versionId(), true);
    View current = p;
    assertThrows(
        DomainException.class, () -> papers.complete(org, admin, current.id(), current.revision()));
  }

  @Test
  void concurrentManualWritesRejectStaleEditor() throws Exception {
    var one = question(space, "SINGLE", "甲");
    var two = question(space, "SINGLE", "乙");
    var p = paper(layout(List.of(), group("g", Type.SINGLE, 1, "1")));
    var gate = new java.util.concurrent.CountDownLatch(1);
    try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      var a =
          pool.submit(
              () -> {
                gate.await();
                try {
                  papers.manual(
                      org,
                      admin,
                      p.id(),
                      p.revision(),
                      "g:1",
                      space,
                      one.refId(),
                      one.versionId(),
                      true);
                  return true;
                } catch (DomainException e) {
                  return false;
                }
              });
      var b =
          pool.submit(
              () -> {
                gate.await();
                try {
                  papers.manual(
                      org,
                      admin,
                      p.id(),
                      p.revision(),
                      "g:1",
                      space,
                      two.refId(),
                      two.versionId(),
                      true);
                  return true;
                } catch (DomainException e) {
                  return false;
                }
              });
      gate.countDown();
      assertNotEquals(a.get(), b.get());
    }
    assertEquals(p.revision() + 1, papers.read(org, admin, p.id()).revision());
  }

  @Test
  void sourceLimitIsAppliedAfterTagFilters() {
    for (int i = 0; i < 4; i++) question(space, "SINGLE", "无关" + i, "other");
    question(space, "SINGLE", "需要甲", "wanted");
    question(space, "SINGLE", "需要乙", "wanted");
    var p = paper(layout(List.of(source(space, "1")), group("g", Type.SINGLE, 2, "1", "wanted")));
    assertTrue(papers.preview(org, admin, p.id(), p.revision(), FillMode.EMPTY, 1L).feasible());
    assertEquals(
        2,
        papers
            .fill(org, admin, p.id(), p.revision(), FillMode.EMPTY, 1L, null)
            .selections()
            .size());
  }

  @Test
  void sourceCandidateOverflowRejectsInsteadOfTruncating() {
    for (int i = 0; i < 4; i++) question(space, "SINGLE", "候选" + i);
    var p = paper(layout(List.of(source(space, "1")), group("g", Type.SINGLE, 1, "1")));
    var error =
        assertThrows(
            DomainException.class,
            () -> papers.fill(org, admin, p.id(), p.revision(), FillMode.EMPTY, 1L, null));
    assertEquals(422, error.status());
    assertTrue(papers.read(org, admin, p.id()).selections().isEmpty());
  }

  @Autowired org.springframework.jdbc.core.JdbcTemplate sql;

  @Test
  void businessOwnerCannotBypassSpaceHandoff() {
    var p = papers.create(org, admin, "交接边界", key());
    sql.update("UPDATE resource SET stage='SPACE' WHERE org_id=? AND id=?", org, p.id());
    assertThrows(DomainException.class, () -> papers.read(org, admin, p.id()));
    assertThrows(DomainException.class, () -> papers.reopen(org, admin, p.id(), p.revision()));
  }
}
