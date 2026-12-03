package com.lazy.examsystem;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lazy.examsystem.common.DomainException;
import com.lazy.examsystem.exam.domain.AnswerValidator;
import com.lazy.examsystem.exam.model.AttemptModel.Answer;
import com.lazy.examsystem.question.model.QuestionContent;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;

class AnswerValidationTest {
  final ObjectMapper json = new ObjectMapper();

  QuestionContent.PublicContent question(String type, String body) {
    try {
      return json.readValue(
              "{\"type\":\"" + type + "\",\"title\":\"题目\",\"body\":" + body + "}",
              QuestionContent.class)
          .publicContent();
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

  String opts = "[{\"id\":\"a\",\"text\":\"甲\"},{\"id\":\"b\",\"text\":\"乙\"}]";

  Map<String, QuestionContent.PublicContent> questions() {
    var out = new LinkedHashMap<String, QuestionContent.PublicContent>();
    out.put("SINGLE", question("SINGLE", "{\"options\":" + opts + "}"));
    out.put("MULTIPLE", question("MULTIPLE", "{\"options\":" + opts + "}"));
    out.put("BOOLEAN", question("BOOLEAN", "{}"));
    out.put("FILL", question("FILL", "{\"blanks\":[\"x\",\"y\"]}"));
    out.put("TEXT", question("TEXT", "{}"));
    out.put("ORDER", question("ORDER", "{\"elements\":" + opts + "}"));
    out.put("MATCH", question("MATCH", "{\"left\":" + opts + ",\"right\":" + opts + "}"));
    out.put(
        "COMPOSITE",
        question(
            "COMPOSITE",
            "{\"children\":[{\"id\":\"c\",\"content\":{\"type\":\"TEXT\",\"body\":{}}}]}"));
    return out;
  }

  Map<String, String> valid() {
    return Map.of(
        "SINGLE",
        "{\"optionId\":\"b\"}",
        "MULTIPLE",
        "{\"optionIds\":[\"b\",\"a\"]}",
        "BOOLEAN",
        "{\"value\":false}",
        "FILL",
        "{\"blanks\":{\"x\":\"回答\"}}",
        "TEXT",
        "{\"text\":\"主观回答\"}",
        "ORDER",
        "{\"order\":[\"b\",\"a\"]}",
        "MATCH",
        "{\"pairs\":[{\"leftId\":\"a\",\"rightId\":\"b\"}]}",
        "COMPOSITE",
        "{\"children\":{\"c\":{\"text\":\"回答\"}}}");
  }

  Map<String, String> invalid() {
    return Map.of(
        "SINGLE",
        "{\"optionId\":\"unknown\"}",
        "MULTIPLE",
        "{\"optionIds\":[\"a\",\"a\"]}",
        "BOOLEAN",
        "{\"text\":\"true\"}",
        "FILL",
        "{\"blanks\":{\"unknown\":\"回答\"}}",
        "TEXT",
        "{\"optionId\":\"a\"}",
        "ORDER",
        "{\"order\":[\"a\",\"a\"]}",
        "MATCH",
        "{\"pairs\":[{\"leftId\":\"a\",\"rightId\":\"a\"},{\"leftId\":\"a\",\"rightId\":\"b\"}]}",
        "COMPOSITE",
        "{\"children\":{\"c\":{\"optionId\":\"a\"}}}");
  }

  @TestFactory
  Stream<DynamicTest> acceptsEightTypesWithoutCheckingCorrectness() {
    return questions().entrySet().stream()
        .map(
            e ->
                DynamicTest.dynamicTest(
                    e.getKey(),
                    () ->
                        assertDoesNotThrow(
                            () ->
                                AnswerValidator.validate(
                                    e.getValue(), answer(valid().get(e.getKey()))))));
  }

  @TestFactory
  Stream<DynamicTest> rejectsInvalidShapeAndIdsForEachType() {
    return questions().entrySet().stream()
        .map(
            e ->
                DynamicTest.dynamicTest(
                    e.getKey(),
                    () ->
                        assertThrows(
                            DomainException.class,
                            () ->
                                AnswerValidator.validate(
                                    e.getValue(), answer(invalid().get(e.getKey()))))));
  }

  @Test
  void partialAndUnansweredInputsAreAllowed() {
    for (var q : questions().values()) {
      AnswerValidator.validate(q, null);
      AnswerValidator.validate(q, answer("{}"));
    }
    AnswerValidator.validate(questions().get("ORDER"), answer("{\"order\":[\"a\"]}"));
  }

  @Test
  void oversizedTextNullBlankAndUnknownChildAreRejected() {
    assertThrows(
        DomainException.class,
        () ->
            AnswerValidator.validate(
                questions().get("TEXT"),
                new Answer(null, null, null, null, "x".repeat(20001), null, null, null)));
    assertThrows(
        DomainException.class,
        () ->
            AnswerValidator.validate(questions().get("FILL"), answer("{\"blanks\":{\"x\":null}}")));
    assertThrows(
        DomainException.class,
        () ->
            AnswerValidator.validate(
                questions().get("COMPOSITE"), answer("{\"children\":{\"missing\":null}}")));
  }
}
