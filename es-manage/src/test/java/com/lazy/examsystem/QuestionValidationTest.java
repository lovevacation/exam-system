package com.lazy.examsystem;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lazy.examsystem.question.domain.QuestionValidator;
import com.lazy.examsystem.question.model.QuestionContent;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;

class QuestionValidationTest {
  private final ObjectMapper json = new ObjectMapper();

  private QuestionContent parse(String body) {
    try {
      return json.readValue(body, QuestionContent.class);
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }

  private String doc(String type, String body, String solution) {
    return "{\"type\":\""
        + type
        + "\",\"title\":\"题目\",\"body\":"
        + body
        + ",\"solution\":"
        + solution
        + "}";
  }

  private String options =
      "\"options\":[{\"id\":\"a\",\"text\":\"A\"},{\"id\":\"b\",\"text\":\"B\"}]";

  private Map<String, String> examples() {
    Map<String, String> out = new LinkedHashMap<>();
    out.put("SINGLE", doc("SINGLE", "{\"text\":\"选择\"," + options + "}", "{\"optionId\":\"a\"}"));
    out.put(
        "MULTIPLE",
        doc("MULTIPLE", "{\"text\":\"多选\"," + options + "}", "{\"optionIds\":[\"a\",\"b\"]}"));
    out.put("BOOLEAN", doc("BOOLEAN", "{\"text\":\"判断\"}", "{\"value\":false}"));
    out.put(
        "FILL",
        doc(
            "FILL",
            "{\"text\":\"填空\",\"blanks\":[\"one\",\"two\"]}",
            "{\"blanks\":{\"one\":{\"accepted\":[\"答\"]},\"two\":{\"manual\":true}}}"));
    out.put("TEXT", doc("TEXT", "{\"text\":\"论述\"}", "{\"text\":\"参考\"}"));
    out.put(
        "ORDER",
        doc(
            "ORDER",
            "{\"text\":\"排序\",\"elements\":[{\"id\":\"a\",\"text\":\"甲\"},{\"id\":\"b\",\"text\":\"乙\"}]}",
            "{\"order\":[\"b\",\"a\"]}"));
    out.put(
        "MATCH",
        doc(
            "MATCH",
            "{\"text\":\"匹配\",\"left\":[{\"id\":\"l\",\"text\":\"左\"}],\"right\":[{\"id\":\"r\",\"text\":\"右\"}]}",
            "{\"pairs\":[{\"leftId\":\"l\",\"rightId\":\"r\"}]}"));
    out.put(
        "COMPOSITE",
        doc(
            "COMPOSITE",
            "{\"text\":\"材料\",\"children\":[{\"id\":\"child\",\"content\":"
                + out.get("TEXT")
                + "}]}",
            "null"));
    return out;
  }

  @TestFactory
  Stream<DynamicTest> allEightTypesValidateAndProject() {
    return examples().entrySet().stream()
        .map(
            e ->
                DynamicTest.dynamicTest(
                    e.getKey(),
                    () -> {
                      var c = parse(e.getValue());
                      QuestionValidator.validate(c, true);
                      var reconstructed = QuestionContent.combine(c.publicContent(), c.answers());
                      assertEquals(c.publicContent(), reconstructed.publicContent());
                      assertEquals(c.answers(), reconstructed.answers());
                      String projection = json.writeValueAsString(c.publicContent());
                      assertFalse(projection.contains("solution"));
                      assertFalse(projection.contains("analysis"));
                    }));
  }

  @Test
  void rejectsUnknownCorrectIdsDuplicateOptionsAndMissingLabels() {
    String one = examples().get("SINGLE");
    assertThrows(
        RuntimeException.class,
        () ->
            QuestionValidator.validate(
                parse(one.replace("\"optionId\":\"a\"", "\"optionId\":\"unknown\"")), true));
    assertThrows(
        RuntimeException.class,
        () -> QuestionValidator.validate(parse(one.replace("\"id\":\"b\"", "\"id\":\"a\"")), true));
    assertThrows(
        RuntimeException.class,
        () ->
            QuestionValidator.validate(
                parse(one.replace("\"text\":\"B\"", "\"text\":\"\"")), true));
  }

  @Test
  void rejectsIncompleteAutomaticFillAndInvalidMatching() {
    assertThrows(
        RuntimeException.class,
        () ->
            QuestionValidator.validate(
                parse(examples().get("FILL").replace("\"accepted\":[\"答\"]", "\"accepted\":[]")),
                true));
    assertThrows(
        RuntimeException.class,
        () ->
            QuestionValidator.validate(
                parse(
                    examples()
                        .get("MATCH")
                        .replace("\"rightId\":\"r\"", "\"rightId\":\"unknown\"")),
                true));
  }

  @Test
  void rejectsRecursiveCompositesAndAllowsIncompleteDraft() {
    var composite = examples().get("COMPOSITE");
    var text = examples().get("TEXT");
    assertThrows(
        RuntimeException.class,
        () -> QuestionValidator.validate(parse(composite.replace(text, composite)), true));
    QuestionValidator.validate(parse("{\"type\":\"SINGLE\"}"), false);
  }

  @Test
  void mathematicalInequalitiesArePlainText() {
    QuestionValidator.validate(
        parse(doc("TEXT", "{\"text\":\"已知 a < b 且 b > c，证明 a<b且b>c\"}", "null")), true);
  }
}
