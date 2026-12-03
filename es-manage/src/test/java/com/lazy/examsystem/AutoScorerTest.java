package com.lazy.examsystem;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lazy.examsystem.common.DomainException;
import com.lazy.examsystem.exam.domain.AutoScorer;
import com.lazy.examsystem.exam.model.AttemptModel.Answer;
import com.lazy.examsystem.exam.model.GradingModel;
import com.lazy.examsystem.paper.domain.PaperRules;
import com.lazy.examsystem.paper.model.PaperModel.*;
import com.lazy.examsystem.paper.model.PaperSnapshotModel.Item;
import com.lazy.examsystem.question.domain.QuestionValidator;
import com.lazy.examsystem.question.model.QuestionContent;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;

class AutoScorerTest {
  ObjectMapper json = new ObjectMapper();
  String opts = "[{\"id\":\"a\",\"text\":\"甲\"},{\"id\":\"b\",\"text\":\"乙\"}]";

  String doc(String type, String body, String solution) {
    return "{\"type\":\""
        + type
        + "\",\"title\":\"题\",\"body\":"
        + body
        + ",\"solution\":"
        + solution
        + "}";
  }

  Map<String, String> examples() {
    var m = new LinkedHashMap<String, String>();
    m.put(
        "SINGLE",
        doc("SINGLE", "{\"text\":\"选择\",\"options\":" + opts + "}", "{\"optionId\":\"a\"}"));
    m.put(
        "MULTIPLE",
        doc(
            "MULTIPLE",
            "{\"text\":\"多选\",\"options\":" + opts + "}",
            "{\"optionIds\":[\"a\",\"b\"]}"));
    m.put("BOOLEAN", doc("BOOLEAN", "{\"text\":\"判断\"}", "{\"value\":false}"));
    m.put(
        "FILL",
        doc(
            "FILL",
            "{\"text\":\"填空\",\"blanks\":[\"x\",\"y\"]}",
            "{\"blanks\":{\"x\":{\"accepted\":[\"A\"]},\"y\":{\"manual\":true}}}"));
    m.put("TEXT", doc("TEXT", "{\"text\":\"解答\"}", "{\"text\":\"参考\"}"));
    m.put(
        "ORDER",
        doc("ORDER", "{\"text\":\"排序\",\"elements\":" + opts + "}", "{\"order\":[\"b\",\"a\"]}"));
    m.put(
        "MATCH",
        doc(
            "MATCH",
            "{\"text\":\"匹配\",\"left\":" + opts + ",\"right\":" + opts + "}",
            "{\"pairs\":[{\"leftId\":\"a\",\"rightId\":\"b\"},{\"leftId\":\"b\",\"rightId\":\"a\"}]}"));
    m.put(
        "COMPOSITE",
        doc(
            "COMPOSITE",
            "{\"text\":\"材料\",\"children\":[{\"id\":\"t\",\"content\":"
                + m.get("TEXT")
                + "},{\"id\":\"b\",\"content\":"
                + m.get("BOOLEAN")
                + "}]}",
            "null"));
    return m;
  }

  QuestionContent question(String type) {
    try {
      return json.readValue(examples().get(type), QuestionContent.class);
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }

  Answer answer(String raw) {
    try {
      return json.readValue(raw, Answer.class);
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }

  Item item(QuestionContent q) {
    var group = new Group("g", q.type(), 1, new BigDecimal("5.00"), null, null, null, null);
    return new Item(
        "g:1",
        new Selection(
            "q",
            "v",
            "space",
            "ref",
            Origin.MANUAL,
            true,
            null,
            PaperRules.grading(group, q.publicContent())),
        q.publicContent(),
        false);
  }

  List<GradingModel.Item> score(String type, String input) {
    var q = question(type);
    QuestionValidator.validate(q, true);
    return AutoScorer.score(item(q), q, answer(input), false);
  }

  Map<String, String> good() {
    return Map.of(
        "SINGLE",
        "{\"optionId\":\"a\"}",
        "MULTIPLE",
        "{\"optionIds\":[\"b\",\"a\"]}",
        "BOOLEAN",
        "{\"value\":false}",
        "FILL",
        "{\"blanks\":{\"x\":\" A \",\"y\":\"人工\"}}",
        "TEXT",
        "{\"text\":\"参考\"}",
        "ORDER",
        "{\"order\":[\"b\",\"a\"]}",
        "MATCH",
        "{\"pairs\":[{\"leftId\":\"b\",\"rightId\":\"a\"},{\"leftId\":\"a\",\"rightId\":\"b\"}]}",
        "COMPOSITE",
        "{\"children\":{\"t\":{\"text\":\"答\"},\"b\":{\"value\":false}}}");
  }

  Map<String, String> wrong() {
    return Map.of(
        "SINGLE",
        "{\"optionId\":\"b\"}",
        "MULTIPLE",
        "{\"optionIds\":[\"a\"]}",
        "BOOLEAN",
        "{\"value\":true}",
        "FILL",
        "{\"blanks\":{\"x\":\"a\",\"y\":\" \"}}",
        "TEXT",
        "{\"text\":\" \"}",
        "ORDER",
        "{\"order\":[\"a\",\"b\"]}",
        "MATCH",
        "{\"pairs\":[{\"leftId\":\"a\",\"rightId\":\"a\"},{\"leftId\":\"b\",\"rightId\":\"b\"}]}",
        "COMPOSITE",
        "{\"children\":{\"t\":{\"text\":\"\"},\"b\":{\"value\":true}}}");
  }

  @TestFactory
  Stream<DynamicTest> scoresAllEightTypes() {
    return examples().keySet().stream()
        .map(
            type ->
                DynamicTest.dynamicTest(
                    type,
                    () -> {
                      var scores = score(type, good().get(type));
                      assertEquals(
                          0,
                          scores.stream()
                              .map(GradingModel.Item::maxScore)
                              .reduce(BigDecimal.ZERO, BigDecimal::add)
                              .compareTo(new BigDecimal("5")));
                      if (Set.of("TEXT", "FILL", "COMPOSITE").contains(type))
                        assertTrue(scores.stream().anyMatch(i -> i.earnedScore() == null));
                      else
                        assertTrue(
                            scores.stream()
                                .allMatch(i -> i.maxScore().compareTo(i.earnedScore()) == 0));
                    }));
  }

  @TestFactory
  Stream<DynamicTest> wrongOrEmptyManualAnswersAreZeroForAllTypes() {
    return examples().keySet().stream()
        .map(
            type ->
                DynamicTest.dynamicTest(
                    type,
                    () ->
                        assertTrue(
                            score(type, wrong().get(type)).stream()
                                .allMatch(
                                    i ->
                                        i.earnedScore() != null
                                            && i.earnedScore().signum() == 0))));
  }

  @Test
  void missingEntireAnswerIsZeroIncludingComposite() {
    for (String type : examples().keySet()) {
      var q = question(type);
      assertTrue(
          AutoScorer.score(item(q), q, null, false).stream()
              .allMatch(i -> i.earnedScore() != null && i.earnedScore().signum() == 0));
    }
  }

  @Test
  void manualFillIsPendingOnlyWhenItHasContent() {
    var scored = score("FILL", good().get("FILL"));
    assertEquals("blank:x", scored.get(0).leafKey());
    assertEquals(0, scored.get(0).earnedScore().compareTo(new BigDecimal("2.50")));
    assertNull(scored.get(1).earnedScore());
  }

  @Test
  void matchingGivesPerPairPointsButOrderIsAllOrNothing() {
    assertEquals(
        0,
        score("MATCH", "{\"pairs\":[{\"leftId\":\"a\",\"rightId\":\"b\"}]}")
            .getFirst()
            .earnedScore()
            .compareTo(new BigDecimal("2.50")));
    assertEquals(0, score("ORDER", "{\"order\":[\"b\"]}").getFirst().earnedScore().signum());
  }

  @Test
  void compositeUsesOnlyLeafItems() {
    var items = score("COMPOSITE", good().get("COMPOSITE"));
    assertEquals(
        List.of("child:t/item", "child:b/item"),
        items.stream().map(GradingModel.Item::leafKey).toList());
    assertEquals(2, items.size());
  }

  @Test
  void absenceMarksEveryLeafAndNeverLeavesPending() {
    var q = question("COMPOSITE");
    assertTrue(
        AutoScorer.score(item(q), q, null, true).stream()
            .allMatch(i -> i.mark().equals("ABSENT") && i.earnedScore().signum() == 0));
  }

  @Test
  void invalidStoredAnswerCannotBeSilentlyGradedZero() {
    assertThrows(DomainException.class, () -> score("SINGLE", "{\"optionId\":\"forged\"}"));
  }

  @Test
  void fractionalPointsSumExactlyWithoutDoubleCounting() throws Exception {
    var q =
        json.readValue(
            doc(
                "FILL",
                "{\"text\":\"填空\",\"blanks\":[\"a\",\"b\",\"c\"]}",
                "{\"blanks\":{\"a\":{\"accepted\":[\"x\"]},\"b\":{\"accepted\":[\"x\"]},\"c\":{\"accepted\":[\"x\"]}}}"),
            QuestionContent.class);
    var group = new Group("g", q.type(), 1, new BigDecimal("1.00"), null, null, null, null);
    var item =
        new Item(
            "g:1",
            new Selection(
                "q",
                "v",
                "s",
                "r",
                Origin.MANUAL,
                true,
                null,
                PaperRules.grading(group, q.publicContent())),
            q.publicContent(),
            false);
    var result =
        AutoScorer.score(
            item, q, answer("{\"blanks\":{\"a\":\"x\",\"b\":\"x\",\"c\":\"x\"}}"), false);
    assertEquals(
        new BigDecimal("1.00"),
        result.stream()
            .map(GradingModel.Item::earnedScore)
            .reduce(BigDecimal.ZERO, BigDecimal::add));
  }
}
