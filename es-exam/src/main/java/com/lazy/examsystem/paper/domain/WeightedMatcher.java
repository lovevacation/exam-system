package com.lazy.examsystem.paper.domain;

import static com.lazy.examsystem.common.DomainException.require;

import java.util.*;

/** Weighted random candidate ordering, then complete bipartite matching. Weights are not quotas. */
public final class WeightedMatcher {
  private WeightedMatcher() {}

  public record Edge(String questionId, double weight) {}

  public record Result(Map<String, String> assignments, List<String> unfilled) {
    public boolean feasible() {
      return unfilled.isEmpty();
    }
  }

  private record Ranked(Edge edge, double rank) {}

  public static Result solve(Map<String, List<Edge>> graph, long seed) {
    Random random = new Random(seed);
    Map<String, List<String>> ordered = new LinkedHashMap<>();
    for (String slot : new TreeSet<>(graph.keySet())) {
      Set<String> unique = new HashSet<>();
      List<Ranked> ranked = new ArrayList<>();
      for (Edge e :
          graph.get(slot).stream().sorted(Comparator.comparing(Edge::questionId)).toList()) {
        require(
            e.questionId() != null
                && unique.add(e.questionId())
                && Double.isFinite(e.weight())
                && e.weight() > 0,
            400,
            "候选ID重复或权重非法");
        ranked.add(new Ranked(e, -Math.log(1.0 - random.nextDouble()) / e.weight()));
      }
      ranked.sort(
          Comparator.comparingDouble(Ranked::rank).thenComparing(r -> r.edge().questionId()));
      ordered.put(slot, ranked.stream().map(r -> r.edge().questionId()).toList());
    }
    List<String> slots =
        ordered.keySet().stream()
            .sorted(
                Comparator.<String>comparingInt(s -> ordered.get(s).size()).thenComparing(s -> s))
            .toList();
    Map<String, String> byQuestion = new HashMap<>(), bySlot = new LinkedHashMap<>();
    List<String> unfilled = new ArrayList<>();
    for (String slot : slots)
      if (!augment(slot, ordered, new HashSet<>(), byQuestion, bySlot)) unfilled.add(slot);
    return new Result(Map.copyOf(bySlot), List.copyOf(unfilled));
  }

  private static boolean augment(
      String slot,
      Map<String, List<String>> ordered,
      Set<String> visited,
      Map<String, String> byQuestion,
      Map<String, String> bySlot) {
    for (String q : ordered.get(slot)) {
      if (!visited.add(q)) continue;
      String old = byQuestion.get(q);
      if (old == null || augment(old, ordered, visited, byQuestion, bySlot)) {
        byQuestion.put(q, slot);
        bySlot.put(slot, q);
        return true;
      }
    }
    return false;
  }
}
