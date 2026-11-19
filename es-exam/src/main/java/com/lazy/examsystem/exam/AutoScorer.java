package com.lazy.examsystem.exam;

import static com.lazy.examsystem.common.DomainException.require;
import static com.lazy.examsystem.question.QuestionContent.list;

import com.lazy.examsystem.exam.AttemptModel.Answer;
import com.lazy.examsystem.exam.GradingModel.Item;
import com.lazy.examsystem.paper.PaperSnapshotModel;
import com.lazy.examsystem.question.QuestionContent;
import com.lazy.examsystem.question.QuestionContent.*;
import java.math.BigDecimal;
import java.util.*;

/** Deterministic grading of the saved snapshot, independent of current question sources. */
public final class AutoScorer {
  private AutoScorer() {}

  public static List<Item> score(
      PaperSnapshotModel.Item item, QuestionContent full, Answer answer, boolean absent) {
    AnswerValidator.validate(full.publicContent(), answer);
    List<Item> out = new ArrayList<>();
    walk(item, full, answer, "", absent, out);
    require(out.size() == item.source().gradingPoints().size(), 409, "快照评分项不一致");
    return List.copyOf(out);
  }

  private static String text(String s) {
    return s == null ? "" : s.trim();
  }

  private static void add(
      PaperSnapshotModel.Item item,
      String key,
      Type type,
      Boolean correct,
      boolean absent,
      List<Item> out) {
    BigDecimal max = item.source().gradingPoints().get(key);
    require(max != null, 409, "快照评分键缺失");
    // 空得分表示待人工阅卷，缺考与已经判错的题项会得到明确的零分。
    BigDecimal earned =
        absent
            ? BigDecimal.ZERO.setScale(2)
            : correct == null && max.signum() > 0
                ? null
                : Boolean.TRUE.equals(correct) ? max : BigDecimal.ZERO.setScale(2);
    out.add(
        new Item(
            item.position(),
            key,
            type.name(),
            item.source().questionId(),
            item.source().versionId(),
            item.source().spaceId(),
            item.source().refId(),
            max,
            earned,
            absent ? "ABSENT" : earned == null ? "PENDING" : "AUTO",
            ""));
  }

  private static void walk(
      PaperSnapshotModel.Item item,
      QuestionContent q,
      Answer a,
      String prefix,
      boolean absent,
      List<Item> out) {
    var solution = q.solution();
    var body = q.body();
    switch (q.type()) {
      case SINGLE ->
          add(
              item,
              prefix + "item",
              q.type(),
              a != null && Objects.equals(a.optionId(), solution.optionId()),
              absent,
              out);
      case MULTIPLE ->
          add(
              item,
              prefix + "item",
              q.type(),
              a != null
                  && new HashSet<>(list(a.optionIds()))
                      .equals(new HashSet<>(list(solution.optionIds()))),
              absent,
              out);
      case BOOLEAN ->
          add(
              item,
              prefix + "item",
              q.type(),
              a != null && Objects.equals(a.value(), solution.value()),
              absent,
              out);
      case ORDER ->
          add(
              item,
              prefix + "item",
              q.type(),
              a != null && list(a.order()).equals(list(solution.order())),
              absent,
              out);
      case TEXT ->
          add(
              item,
              prefix + "item",
              q.type(),
              a == null || text(a.text()).isEmpty() ? false : null,
              absent,
              out);
      case FILL -> {
        for (String blank : list(body.blanks())) {
          String value = a == null || a.blanks() == null ? "" : text(a.blanks().get(blank));
          var expected = solution.blanks().get(blank);
          Boolean correct;
          if (value.isEmpty()) correct = Boolean.FALSE;
          else if (expected.manual()) correct = null;
          else
            correct =
                list(expected.accepted()).stream().map(AutoScorer::text).anyMatch(value::equals);
          add(item, prefix + "blank:" + blank, q.type(), correct, absent, out);
        }
      }
      case MATCH -> {
        var chosen = new HashMap<String, String>();
        if (a != null) list(a.pairs()).forEach(p -> chosen.put(p.leftId(), p.rightId()));
        var expected = new HashMap<String, String>();
        list(solution.pairs()).forEach(p -> expected.put(p.leftId(), p.rightId()));
        for (var left : list(body.left()))
          add(
              item,
              prefix + "pair:" + left.id(),
              q.type(),
              Objects.equals(chosen.get(left.id()), expected.get(left.id())),
              absent,
              out);
      }
      case COMPOSITE -> {
        for (var c : list(body.children()))
          walk(
              item,
              c.content(),
              a == null || a.children() == null ? null : a.children().get(c.id()),
              prefix + "child:" + c.id() + "/",
              absent,
              out);
      }
    }
  }
}
