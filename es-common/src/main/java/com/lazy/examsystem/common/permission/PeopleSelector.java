package com.lazy.examsystem.common.permission;

import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.persistence.Rows.*;
import java.util.*;

/** Resolves coordinates only. The calling business must authorize context and apply eligibility. */
public final class PeopleSelector {
  private PeopleSelector() {}

  public record Coordinate(String nodeId, String roleId) {}

  public record Person(String memberId, String name, List<Coordinate> sources) {}

  public static List<Coordinate> normalize(
      PermissionGraph graph, String context, List<Coordinate> input) {
    require(input != null && !input.isEmpty() && input.size() <= 100, 400, "请选择1至100个人员坐标");
    require(graph.nodes.containsKey(context), 404, "层级不存在");
    var sorted = new TreeMap<String, Coordinate>();
    for (Coordinate c : input) {
      require(c != null && c.nodeId() != null && c.roleId() != null, 400, "人员坐标必须提供层级和身份");
      Role role = graph.role(c.roleId());
      require(
          role.enabled() && role.nodeId().equals(c.nodeId()) && graph.inside(c.nodeId(), context),
          404,
          "候选坐标不在本场范围内或不可用");
      sorted.put(c.nodeId() + ":" + c.roleId(), c);
    }
    return List.copyOf(sorted.values());
  }

  /** 合并所有选中身份的有效成员，并记录每位成员命中的来源坐标。 */
  public static List<Person> resolve(
      PermissionGraph graph,
      String context,
      List<Coordinate> coordinates,
      List<Member> eligible,
      int max) {
    List<Coordinate> cs = normalize(graph, context, coordinates);
    List<Person> out = new ArrayList<>();
    for (Member m :
        eligible.stream()
            .filter(Member::active)
            .sorted(Comparator.comparing(Member::id))
            .toList()) {
      if (!graph.inPopulation(m.id(), context)) continue;
      Set<String> held = new HashSet<>(graph.held(m.id()).stream().map(Role::id).toList());
      var sources = cs.stream().filter(c -> held.contains(c.roleId())).toList();
      if (!sources.isEmpty()) {
        require(out.size() < max, 422, "候选人数超过同步上限，请缩小选择范围");
        out.add(new Person(m.id(), m.name(), sources));
      }
    }
    return List.copyOf(out);
  }
}
