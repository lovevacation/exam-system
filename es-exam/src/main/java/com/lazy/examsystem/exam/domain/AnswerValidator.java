package com.lazy.examsystem.exam.domain;

import static com.lazy.examsystem.common.DomainException.require;
import static com.lazy.examsystem.question.model.QuestionContent.list;

import com.lazy.examsystem.exam.model.AttemptModel.Answer;
import com.lazy.examsystem.question.model.QuestionContent.*;
import java.util.*;

/** Validates submitted shape and real IDs only. Never compares against a reference answer. */
public final class AnswerValidator {
  private AnswerValidator() {}

  public static void validate(PublicContent q, Answer a) {
    if (a == null) return;
    Type t = q.type();
    var b = q.body();
    require(t == Type.SINGLE || a.optionId() == null, 400, "作答字段与题型不符");
    require(t == Type.MULTIPLE || a.optionIds() == null, 400, "作答字段与题型不符");
    require(t == Type.BOOLEAN || a.value() == null, 400, "作答字段与题型不符");
    require(t == Type.FILL || a.blanks() == null, 400, "作答字段与题型不符");
    require(t == Type.TEXT || a.text() == null, 400, "作答字段与题型不符");
    require(t == Type.ORDER || a.order() == null, 400, "作答字段与题型不符");
    require(t == Type.MATCH || a.pairs() == null, 400, "作答字段与题型不符");
    require(t == Type.COMPOSITE || a.children() == null, 400, "作答字段与题型不符");
    switch (t) {
      case SINGLE -> {
        if (a.optionId() != null) require(ids(b.options()).contains(a.optionId()), 400, "作答选项不存在");
      }
      case MULTIPLE -> subset(a.optionIds(), ids(b.options()));
      case BOOLEAN -> {}
      case FILL -> {
        if (a.blanks() != null) {
          require(
              new HashSet<>(list(b.blanks())).containsAll(a.blanks().keySet()), 400, "作答填空项不存在");
          a.blanks().values().forEach(v -> text(v, 4000));
        }
      }
      case TEXT -> {
        if (a.text() != null) text(a.text(), 20000);
      }
      case ORDER -> subset(a.order(), ids(b.elements()));
      case MATCH -> {
        Set<String> left = ids(b.left()),
            right = ids(b.right()),
            ls = new HashSet<>(),
            rs = new HashSet<>();
        require(list(a.pairs()).size() <= left.size(), 400, "匹配项过多");
        for (Pair p : list(a.pairs()))
          require(
              p != null
                  && left.contains(p.leftId())
                  && right.contains(p.rightId())
                  && ls.add(p.leftId())
                  && rs.add(p.rightId()),
              400,
              "匹配作答须使用真实ID且一对一");
      }
      case COMPOSITE -> {
        if (a.children() != null) {
          Map<String, PublicContent> children = new HashMap<>();
          list(b.children()).forEach(c -> children.put(c.id(), c.content()));
          require(children.keySet().containsAll(a.children().keySet()), 400, "作答子题不存在");
          a.children().forEach((k, v) -> validate(children.get(k), v));
        }
      }
    }
  }

  private static Set<String> ids(List<Option> options) {
    var ids = new HashSet<String>();
    for (var o : list(options)) ids.add(o.id());
    return ids;
  }

  private static void subset(List<String> selected, Set<String> valid) {
    if (selected == null) return;
    require(
        selected.size() <= valid.size()
            && valid.containsAll(selected)
            && new HashSet<>(selected).size() == selected.size(),
        400,
        "作答含未知或重复ID");
  }

  private static void text(String s, int max) {
    require(s != null && s.length() <= max, 400, "作答文本为空值或超过长度限制");
  }
}
