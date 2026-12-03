package com.lazy.examsystem.paper.domain;

import static com.lazy.examsystem.common.DomainException.require;
import static com.lazy.examsystem.paper.model.PaperModel.*;

import com.lazy.examsystem.question.model.QuestionContent.*;
import java.math.BigDecimal;
import java.util.*;

/** 验证试卷结构、题槽和组卷规则。 */
public final class PaperRules {
  private PaperRules() {}

  private static final BigDecimal MAX = new BigDecimal("9999999999.99");

  public static BigDecimal score(BigDecimal value) {
    require(
        value != null && value.scale() <= 2 && value.signum() >= 0 && value.compareTo(MAX) <= 0,
        400,
        "分值须非负、最多两位小数且不超范围");
    return value;
  }

  private static void id(String id) {
    require(id != null && id.matches("[A-Za-z0-9_-]{1,32}"), 400, "结构ID须为1至32位字母、数字、下划线或横线");
  }

  private static void text(String value, int max) {
    require(value != null && !value.isBlank() && value.length() <= max, 400, "名称或文本长度非法");
  }

  public static void sources(List<Source> sources) {
    require(list(sources).size() <= 20, 400, "每组最多20个来源");
    Set<String> keys = new HashSet<>();
    for (Source s : list(sources)) {
      require(
          s != null
              && s.spaceId() != null
              && !s.spaceId().isBlank()
              && s.spaceId().length() <= 36
              && (s.directoryId() == null || s.directoryId().length() <= 36),
          400,
          "来源定位非法");
      require(keys.add(s.spaceId() + "/" + s.directoryId()), 400, "来源空间与目录重复");
      require(
          s.weight() != null
              && s.weight().scale() <= 4
              && s.weight().signum() >= 0
              && s.weight().compareTo(new BigDecimal("1000000")) <= 0,
          400,
          "权重须为0至1000000且最多四位小数");
    }
  }

  public static List<Position> positions(Structure structure) {
    require(structure != null, 400, "结构必填");
    sources(structure.sources());
    require(list(structure.sections()).size() <= 20, 400, "最多20个章节");
    Set<String> sections = new HashSet<>(), groups = new HashSet<>(), sourceKeys = new HashSet<>();
    List<Position> out = new ArrayList<>();
    BigDecimal total = BigDecimal.ZERO;
    for (Source src : list(structure.sources()))
      sourceKeys.add(src.spaceId() + "/" + src.directoryId());
    for (Section section : list(structure.sections())) {
      require(section != null, 400, "章节不能为空");
      id(section.id());
      text(section.title(), 200);
      require(sections.add(section.id()), 400, "章节ID重复");
      require(list(section.groups()).size() <= 200, 400, "题组过多");
      for (Group g : list(section.groups())) {
        require(g != null && g.type() != null, 400, "题组与题型必填");
        id(g.id());
        require(groups.add(g.id()), 400, "题组ID须全卷唯一");
        require(g.count() >= 1 && g.count() <= 200, 400, "每组题量须为1至200");
        score(g.maxScore());
        if (g.detailScores() != null && !g.detailScores().isEmpty()) {
          require(g.detailScores().size() <= 5000, 400, "细项分值过多");
          BigDecimal sum = BigDecimal.ZERO;
          for (var e : g.detailScores().entrySet()) {
            require(
                e.getKey() != null && !e.getKey().isBlank() && e.getKey().length() <= 200,
                400,
                "细项键非法");
            sum = sum.add(score(e.getValue()));
          }
          require(sum.compareTo(g.maxScore()) == 0, 400, "自定义细项之和必须等于每题满分");
        }
        require(
            list(g.tags()).size() <= 20
                && new HashSet<>(list(g.tags())).size() == list(g.tags()).size(),
            400,
            "标签过多或重复");
        for (String tag : list(g.tags())) text(tag, 50);
        sources(g.sources());
        for (Source src : list(g.sources()))
          sourceKeys.add(src.spaceId() + "/" + src.directoryId());
        for (int i = 1; i <= g.count(); i++) {
          out.add(new Position(g.id() + ":" + i, section.id(), g));
          require(out.size() <= 200, 400, "同步组卷最多200个题位");
          total = total.add(g.maxScore());
        }
      }
    }
    require(sourceKeys.size() <= 20, 400, "全卷最多20种空间／目录来源");
    score(total);
    return List.copyOf(out);
  }

  public static BigDecimal total(List<Position> positions) {
    return positions.stream()
        .map(p -> p.group().maxScore())
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  private static Map<String, BigDecimal> normalized(Map<String, BigDecimal> values) {
    Map<String, BigDecimal> out = new TreeMap<>();
    if (values != null) values.forEach((k, v) -> out.put(k, v.setScale(2)));
    return out;
  }

  public static boolean sameRule(Group a, Group b) {
    return a.type() == b.type()
        && a.maxScore().compareTo(b.maxScore()) == 0
        && normalized(a.detailScores()).equals(normalized(b.detailScores()))
        && list(a.tags()).equals(list(b.tags()))
        && a.difficulty() == b.difficulty();
  }

  public static Map<String, BigDecimal> scalarGrading(Group group) {
    if (group.detailScores() == null || group.detailScores().isEmpty())
      return Map.of("item", group.maxScore().setScale(2));
    require(group.detailScores().keySet().equals(Set.of("item")), 400, "普通题分值键应为item");
    return normalized(group.detailScores());
  }

  public static boolean matches(Group g, Type type, List<String> tags, Difficulty difficulty) {
    return g.type() == type
        && (g.difficulty() == null || g.difficulty() == difficulty)
        && new HashSet<>(list(tags)).containsAll(list(g.tags()));
  }

  /** 将一题的分值按计分叶项分配，默认把无法均分的余数逐项补足。 */
  public static Map<String, BigDecimal> grading(Group group, PublicContent content) {
    require(group.type() == content.type(), 400, "题型与题组不符");
    List<String> leaves = leaves(content, "");
    require(!leaves.isEmpty(), 400, "题目没有计分项");
    if (group.detailScores() != null && !group.detailScores().isEmpty()) {
      require(group.detailScores().keySet().equals(new HashSet<>(leaves)), 400, "自定义分值键与题目计分项不符");
      return normalized(group.detailScores());
    }
    long cents = group.maxScore().movePointRight(2).longValueExact(),
        each = cents / leaves.size(),
        remainder = cents % leaves.size();
    Map<String, BigDecimal> out = new LinkedHashMap<>();
    for (int i = 0; i < leaves.size(); i++)
      out.put(leaves.get(i), BigDecimal.valueOf(each + (i < remainder ? 1 : 0), 2));
    return out;
  }

  private static List<String> leaves(PublicContent q, String prefix) {
    return switch (q.type()) {
      case FILL -> list(q.body().blanks()).stream().map(k -> prefix + "blank:" + k).toList();
      case MATCH -> list(q.body().left()).stream().map(k -> prefix + "pair:" + k.id()).toList();
      case COMPOSITE ->
          list(q.body().children()).stream()
              .flatMap(c -> leaves(c.content(), prefix + "child:" + c.id() + "/").stream())
              .toList();
      default -> List.of(prefix + "item");
    };
  }
}
