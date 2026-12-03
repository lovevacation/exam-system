package com.lazy.examsystem.question.domain;

import static com.lazy.examsystem.common.DomainException.require;
import static com.lazy.examsystem.question.model.QuestionContent.*;

import com.lazy.examsystem.question.model.QuestionContent;
import java.util.*;

/** 校验各题型的题面、答案结构和发布完整性。 */
public final class QuestionValidator {
  private QuestionValidator() {}

  private static void text(String value, int max) {
    require(value == null || value.length() <= max, 400, "文本过长");
    require(
        value == null || !value.matches("(?s).*</?[A-Za-z][A-Za-z0-9:-]*(?:\\s+[^<>]*)?/?>.*"),
        400,
        "题目只接受纯文本，不接受HTML标签");
  }

  private static Set<String> ids(List<String> values) {
    require(values.size() <= 100, 400, "条目过多");
    Set<String> out = new HashSet<>();
    for (String id : values) {
      require(id != null && id.matches("[A-Za-z0-9_-]{1,64}") && out.add(id), 400, "条目ID非法或重复");
    }
    return out;
  }

  private static Set<String> options(List<Option> values) {
    for (Option o : values) {
      require(o != null, 400, "选项不能为空");
      text(o.text(), 10000);
    }
    return ids(values.stream().map(Option::id).toList());
  }

  /** 完整性规则在发布版本或保存快照时启用，草稿允许部分内容暂缺。 */
  public static void validate(QuestionContent q, boolean complete) {
    validate(q, complete, 0);
  }

  private static void validate(QuestionContent q, boolean complete, int depth) {
    require(q != null && q.type() != null, 400, "题型必填");
    text(q.title(), 200);
    text(q.analysis(), 30000);
    require(list(q.tags()).size() <= 20, 400, "标签过多");
    for (String t : list(q.tags())) {
      require(t != null && !t.isBlank(), 400, "标签不能为空");
      text(t, 50);
      require(!t.matches("(?s).*[\\p{Cntrl}].*"), 400, "标签不允许控制字符");
    }
    require(new HashSet<>(list(q.tags())).size() == list(q.tags()).size(), 400, "标签重复");
    if (complete && depth == 0) require(q.title() != null && !q.title().isBlank(), 400, "标题必填");
    Body b = q.body();
    Solution s = q.solution();
    require(!complete || b != null, 400, "题面必填");
    if (b == null) {
      require(s == null, 400, "没有题面不能填写答案");
      return;
    }
    text(b.text(), 30000);
    if (s != null) text(s.text(), 30000);
    Set<String> opt = options(list(b.options())),
        blanks = ids(list(b.blanks())),
        elements = options(list(b.elements())),
        left = options(list(b.left())),
        right = options(list(b.right()));
    ids(list(b.attachments()));
    if (s != null) {
      ids(list(s.attachments()));
      ids(list(s.optionIds()));
      ids(list(s.order()));
    }
    List<Child> children = list(b.children());
    require(children.size() <= 50, 400, "子题过多");
    require(q.type() == Type.COMPOSITE || children.isEmpty(), 400, "非组合题不能包含子题");
    if (q.type() == Type.COMPOSITE) {
      require(depth == 0, 400, "不支持递归组合题");
      Set<String> seen = new HashSet<>();
      for (Child child : children) {
        require(child != null && child.id() != null && seen.add(child.id()), 400, "子题ID重复或缺失");
        ids(List.of(child.id()));
        validate(child.content(), complete, depth + 1);
      }
      if (complete) require(!children.isEmpty(), 400, "组合题至少有一个子题");
    }
    require(q.type() == Type.SINGLE || q.type() == Type.MULTIPLE || opt.isEmpty(), 400, "该题型不接受选项");
    require(q.type() == Type.FILL || blanks.isEmpty(), 400, "该题型不接受填空项");
    require(q.type() == Type.ORDER || elements.isEmpty(), 400, "该题型不接受排序元素");
    require(q.type() == Type.MATCH || (left.isEmpty() && right.isEmpty()), 400, "该题型不接受匹配项");
    if (s != null) {
      require(q.type() == Type.SINGLE || s.optionId() == null, 400, "答案结构与题型不符");
      require(q.type() == Type.MULTIPLE || list(s.optionIds()).isEmpty(), 400, "答案结构与题型不符");
      require(q.type() == Type.BOOLEAN || s.value() == null, 400, "答案结构与题型不符");
      require(
          q.type() == Type.FILL || s.blanks() == null || s.blanks().isEmpty(), 400, "答案结构与题型不符");
      require(q.type() == Type.ORDER || list(s.order()).isEmpty(), 400, "答案结构与题型不符");
      require(q.type() == Type.MATCH || list(s.pairs()).isEmpty(), 400, "答案结构与题型不符");
      if (s.optionId() != null) require(opt.contains(s.optionId()), 400, "正确选项不存在");
      require(opt.containsAll(list(s.optionIds())), 400, "正确选项不存在");
      require(elements.containsAll(list(s.order())), 400, "排序答案包含未知元素");
      if (s.blanks() != null)
        for (var e : s.blanks().entrySet()) {
          require(blanks.contains(e.getKey()) && e.getValue() != null, 400, "填空答案未知");
          var answer = e.getValue();
          require(list(answer.accepted()).size() <= 20, 400, "候选答案过多");
          for (String accepted : list(answer.accepted())) {
            require(accepted != null && !accepted.isBlank(), 400, "填空答案不能为空");
            text(accepted, 2000);
          }
          if (complete && !answer.manual())
            require(!list(answer.accepted()).isEmpty(), 400, "自动评分填空必须有答案");
        }
      Set<String> ls = new HashSet<>(), rs = new HashSet<>();
      for (Pair p : list(s.pairs()))
        require(
            p != null
                && left.contains(p.leftId())
                && right.contains(p.rightId())
                && ls.add(p.leftId())
                && rs.add(p.rightId()),
            400,
            "匹配答案必须一对一且ID真实");
    }
    if (!complete) return;
    for (var collection :
        List.of(list(b.options()), list(b.elements()), list(b.left()), list(b.right())))
      for (Option option : collection)
        require(option.text() != null && !option.text().isBlank(), 400, "选项或元素文本不能为空");
    require(b.text() != null && !b.text().isBlank(), 400, "题干必填");
    switch (q.type()) {
      case SINGLE ->
          require(opt.size() >= 2 && s != null && s.optionId() != null, 400, "单选题至少两个选项且有一个正确答案");
      case MULTIPLE ->
          require(
              opt.size() >= 2 && s != null && !list(s.optionIds()).isEmpty(), 400, "多选题需要选项和正确集合");
      case BOOLEAN -> require(s != null && s.value() != null, 400, "判断题答案必须为布尔值");
      case FILL ->
          require(
              !blanks.isEmpty()
                  && s != null
                  && s.blanks() != null
                  && s.blanks().keySet().equals(blanks),
              400,
              "每个空必须有答案或标为人工");
      case ORDER ->
          require(
              elements.size() >= 2 && s != null && new HashSet<>(list(s.order())).equals(elements),
              400,
              "排序答案须覆盖所有元素");
      case MATCH ->
          require(
              !left.isEmpty()
                  && left.size() == right.size()
                  && s != null
                  && list(s.pairs()).size() == left.size(),
              400,
              "匹配题须完整一对一");
      case TEXT, COMPOSITE -> {}
    }
  }
}
