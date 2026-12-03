package com.lazy.examsystem.question.model;

import java.util.*;

/** All text is plain text, not trusted HTML. No score belongs to source questions. */
public record QuestionContent(
    Type type,
    String title,
    List<String> tags,
    Difficulty difficulty,
    Body body,
    Solution solution,
    String analysis) {
  public enum Type {
    SINGLE,
    MULTIPLE,
    BOOLEAN,
    FILL,
    TEXT,
    ORDER,
    MATCH,
    COMPOSITE
  }

  public enum Difficulty {
    EASY,
    MEDIUM,
    HARD
  }

  public enum Purpose {
    BODY,
    ANSWER
  }

  public record Option(String id, String text) {}

  public record BlankAnswer(boolean manual, List<String> accepted) {}

  public record Pair(String leftId, String rightId) {}

  public record Child(String id, QuestionContent content) {}

  public record Body(
      String text,
      List<Option> options,
      List<String> blanks,
      List<Option> elements,
      List<Option> left,
      List<Option> right,
      List<Child> children,
      List<String> attachments) {}

  public record Solution(
      String optionId,
      List<String> optionIds,
      Boolean value,
      Map<String, BlankAnswer> blanks,
      String text,
      List<String> order,
      List<Pair> pairs,
      List<String> attachments) {}

  public record PublicChild(String id, PublicContent content) {}

  public record PublicBody(
      String text,
      List<Option> options,
      List<String> blanks,
      List<Option> elements,
      List<Option> left,
      List<Option> right,
      List<PublicChild> children,
      List<String> attachments) {}

  public record PublicContent(
      Type type, String title, List<String> tags, Difficulty difficulty, PublicBody body) {}

  public record Answers(Solution solution, String analysis, Map<String, Answers> children) {}

  public static <T> List<T> list(List<T> v) {
    return v == null ? List.of() : v;
  }

  /** 递归生成题面投影，组合题子题也只返回公开部分。 */
  public PublicContent publicContent() {
    Body b = body;
    return new PublicContent(
        type,
        title,
        tags,
        difficulty,
        new PublicBody(
            b.text,
            b.options,
            b.blanks,
            b.elements,
            b.left,
            b.right,
            list(b.children).stream()
                .map(c -> new PublicChild(c.id, c.content.publicContent()))
                .toList(),
            b.attachments));
  }

  public Answers answers() {
    Map<String, Answers> children = new LinkedHashMap<>();
    for (Child c : list(body.children)) children.put(c.id, c.content.answers());
    return new Answers(solution, analysis, children);
  }

  public static QuestionContent combine(PublicContent p, Answers a) {
    PublicBody b = p.body;
    return new QuestionContent(
        p.type,
        p.title,
        p.tags,
        p.difficulty,
        new Body(
            b.text,
            b.options,
            b.blanks,
            b.elements,
            b.left,
            b.right,
            list(b.children).stream()
                .map(c -> new Child(c.id, combine(c.content, a.children.get(c.id))))
                .toList(),
            b.attachments),
        a.solution,
        a.analysis);
  }

  public Map<Purpose, Set<String>> attachmentIds() {
    Map<Purpose, Set<String>> result = new EnumMap<>(Purpose.class);
    for (Purpose p : Purpose.values()) result.put(p, new LinkedHashSet<>());
    collect(this, result);
    return result;
  }

  private static void collect(QuestionContent q, Map<Purpose, Set<String>> out) {
    if (q.body != null) {
      out.get(Purpose.BODY).addAll(list(q.body.attachments));
      for (Child c : list(q.body.children)) collect(c.content, out);
    }
    if (q.solution != null) out.get(Purpose.ANSWER).addAll(list(q.solution.attachments));
  }
}
