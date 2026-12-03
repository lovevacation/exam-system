package com.lazy.examsystem;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lazy.examsystem.paper.domain.PaperRules;
import com.lazy.examsystem.paper.domain.WeightedMatcher;
import com.lazy.examsystem.paper.model.PaperModel.*;
import com.lazy.examsystem.question.model.QuestionContent.*;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;

class PaperAlgorithmTest {
  private WeightedMatcher.Edge edge(String id, double weight) {
    return new WeightedMatcher.Edge(id, weight);
  }

  @Test
  void exhaustiveThreeByThreeMatchingAgainstPermutationOracle() {
    for (int bits = 0; bits < 512; bits++) {
      Map<String, List<WeightedMatcher.Edge>> graph = new LinkedHashMap<>();
      for (int row = 0; row < 3; row++) {
        List<WeightedMatcher.Edge> edges = new ArrayList<>();
        for (int col = 0; col < 3; col++)
          if ((bits & (1 << (row * 3 + col))) != 0) edges.add(edge("q" + col, 1));
        graph.put("s" + row, edges);
      }
      boolean feasible = false;
      for (int a = 0; a < 3; a++)
        for (int b = 0; b < 3; b++)
          for (int c = 0; c < 3; c++)
            if (a != b
                && a != c
                && b != c
                && contains(graph, "s0", "q" + a)
                && contains(graph, "s1", "q" + b)
                && contains(graph, "s2", "q" + c)) feasible = true;
      var result = WeightedMatcher.solve(graph, 17);
      assertEquals(feasible, result.feasible(), "graph=" + bits);
      if (feasible) {
        assertEquals(3, new HashSet<>(result.assignments().values()).size());
        for (var e : result.assignments().entrySet())
          assertTrue(contains(graph, e.getKey(), e.getValue()));
      }
    }
  }

  private boolean contains(Map<String, List<WeightedMatcher.Edge>> graph, String slot, String q) {
    return graph.get(slot).stream().anyMatch(e -> e.questionId().equals(q));
  }

  @Test
  void weightedPreferenceIsMeasurableAndReproducible() {
    var graph = Map.of("one", List.of(edge("low", 1), edge("high", 9)));
    Random seeds = new Random(1122);
    int high = 0;
    for (int i = 0; i < 10000; i++)
      if (WeightedMatcher.solve(graph, seeds.nextLong()).assignments().get("one").equals("high"))
        high++;
    assertTrue(high > 8200 && high < 9700, "high weight count=" + high);
    assertEquals(WeightedMatcher.solve(graph, 99), WeightedMatcher.solve(graph, 99));
  }

  @Test
  void hardConstraintsWinOverPreference() {
    var graph =
        Map.of("wide", List.of(edge("a", 1000), edge("b", 1)), "narrow", List.of(edge("a", 1)));
    var result = WeightedMatcher.solve(graph, 3);
    assertTrue(result.feasible());
    assertEquals("b", result.assignments().get("wide"));
    assertEquals("a", result.assignments().get("narrow"));
  }

  @Test
  void invalidEdgesAreRejected() {
    assertThrows(
        RuntimeException.class, () -> WeightedMatcher.solve(Map.of("s", List.of(edge("q", 0))), 1));
    assertThrows(
        RuntimeException.class,
        () -> WeightedMatcher.solve(Map.of("s", List.of(edge("q", Double.NaN))), 1));
    assertThrows(
        RuntimeException.class,
        () -> WeightedMatcher.solve(Map.of("s", List.of(edge("q", 1), edge("q", 2))), 1));
  }

  @Test
  void equalSplitUsesExactCentsAndCustomKeysMustMatch() throws Exception {
    var content =
        new ObjectMapper()
            .readValue(
                "{\"type\":\"FILL\",\"title\":\"填空\",\"body\":{\"text\":\"题干\",\"blanks\":[\"a\",\"b\",\"c\"]}}",
                PublicContent.class);
    Group group = new Group("g", Type.FILL, 1, new BigDecimal("1.00"), null, null, null, null);
    var points = PaperRules.grading(group, content);
    assertEquals(new BigDecimal("0.34"), points.get("blank:a"));
    assertEquals(
        new BigDecimal("1.00"), points.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
    assertThrows(
        RuntimeException.class,
        () ->
            PaperRules.grading(
                new Group(
                    "g",
                    Type.FILL,
                    1,
                    BigDecimal.ONE,
                    Map.of("wrong", BigDecimal.ONE),
                    null,
                    null,
                    null),
                content));
  }

  @Test
  void decimalLimitsAndInvalidWeightsAreRejected() {
    assertThrows(RuntimeException.class, () -> PaperRules.score(new BigDecimal("0.001")));
    assertThrows(RuntimeException.class, () -> PaperRules.score(BigDecimal.valueOf(-1)));
    assertThrows(
        RuntimeException.class,
        () -> PaperRules.sources(List.of(new Source("s", null, BigDecimal.valueOf(-1)))));
    assertThrows(
        RuntimeException.class,
        () -> PaperRules.sources(List.of(new Source("s", null, new BigDecimal("0.00001")))));
    PaperRules.sources(List.of(new Source("s", null, BigDecimal.ZERO)));
  }

  @Test
  void duplicateGroupsAndExcessivePositionsAreRejected() {
    Group group = new Group("g", Type.SINGLE, 101, BigDecimal.ONE, null, null, null, null);
    assertThrows(
        RuntimeException.class,
        () ->
            PaperRules.positions(
                new Structure(null, List.of(new Section("s", "章节", List.of(group, group))))));
    assertThrows(
        RuntimeException.class,
        () ->
            PaperRules.positions(
                new Structure(
                    null,
                    List.of(
                        new Section(
                            "s",
                            "章节",
                            List.of(
                                new Group(
                                    "g",
                                    Type.SINGLE,
                                    201,
                                    BigDecimal.ONE,
                                    null,
                                    null,
                                    null,
                                    null)))))));
  }

  @Test
  void compositeScoresOnlyLeavesWithoutDoubleCounting() throws Exception {
    var content =
        new ObjectMapper()
            .readValue(
                "{\"type\":\"COMPOSITE\",\"body\":{\"children\":[{\"id\":\"x\",\"content\":{\"type\":\"SINGLE\",\"body\":{}}},{\"id\":\"y\",\"content\":{\"type\":\"FILL\",\"body\":{\"blanks\":[\"a\",\"b\"]}}}]}}",
                PublicContent.class);
    var points =
        PaperRules.grading(
            new Group("g", Type.COMPOSITE, 1, BigDecimal.ONE, null, null, null, null), content);
    assertEquals(Set.of("child:x/item", "child:y/blank:a", "child:y/blank:b"), points.keySet());
    assertEquals(
        new BigDecimal("1.00"), points.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
  }
}
