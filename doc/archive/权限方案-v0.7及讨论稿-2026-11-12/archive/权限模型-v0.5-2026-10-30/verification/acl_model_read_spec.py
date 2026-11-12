"""普通资源使用的离线参考模型；不导入或测试项目实现。

仅核对 doc/model/权限读取用例.json 中的业务示例。
管理员写入资格、公共／根入口、组织隔离和业务状态不在执行范围。
"""

from copy import deepcopy
import json
from pathlib import Path


def path_to_root(node, parents):
    result = []
    seen = set()
    while node is not None:
        if node not in parents or node in seen:
            raise ValueError("无效父引用或结构成环")
        result.append(node)
        seen.add(node)
        node = parents[node]
    return result


def evaluate_case(base, case):
    groups = dict(base["group_parents"])
    resources = dict(base["resource_parents"])
    groups.update(case.get("group_parent_changes", {}))
    resources.update(case.get("resource_parent_changes", {}))
    for node in groups:
        path_to_root(node, groups)
    for node in resources:
        path_to_root(node, resources)

    entries = {}
    for row in base["entries"]:
        key = (row["group"], row["resource"], row["action"])
        if key in entries:
            raise ValueError("同键存在多个当前值")
        entries[key] = (row["effect"], row["admin_manage"])
    for group, resource, action, effect, management in case.get("put", []):
        entries[(group, resource, action)] = (effect, management)
    for key in case.get("remove", []):
        del entries[tuple(key)]
    for (group, resource, _), (effect, management) in entries.items():
        if group not in groups or resource not in resources:
            raise ValueError("条目引用未知节点")
        if effect not in {"ALLOW", "NONE", "INHERIT_GROUP"}:
            raise ValueError("未知权限值")
        if not isinstance(management, bool):
            raise ValueError("管理值必须明确为布尔值")

    memberships = set(case["memberships"])
    for group in memberships:
        if not set(path_to_root(group, groups)).issubset(memberships):
            raise ValueError("成员归属未满足祖先包含")
    frontier = sorted(
        group for group in memberships
        if not any(group in path_to_root(other, groups)[1:]
                   for other in memberships)
    )
    before_read = deepcopy(entries)

    def use(group, original_resource, action):
        if group is None:
            return False, []
        for resource in path_to_root(original_resource, resources):
            row = entries.get((group, resource, action))
            if row is None:
                continue
            effect, _management = row
            trace = [[group, resource, effect]]
            if effect == "INHERIT_GROUP":
                value, parent_trace = use(groups[group], original_resource, action)
                return value, trace + parent_trace
            return effect == "ALLOW", trace
        return False, []

    branches = {group: use(group, case.get("resource", "F"), case["action"])
                for group in frontier}
    result = any(value for value, _trace in branches.values())
    if frontier != case["frontier"] or result != case["expected"]:
        raise AssertionError((case["id"], frontier, result, branches))
    for group, expected_trace in case.get("trace", {}).items():
        if branches[group][1] != expected_trace:
            raise AssertionError((case["id"], "引用路径错误", branches[group][1]))
    for group, resource, action, effect, management in case.get("entry_assert", []):
        if entries[(group, resource, action)] != (effect, management):
            raise AssertionError((case["id"], "原始条目被改变"))
    if entries != before_read:
        raise AssertionError((case["id"], "求值修改了原始配置"))


def main():
    fixture = Path(__file__).resolve().parents[1] / "model" / "权限读取用例.json"
    data = json.loads(fixture.read_text(encoding="utf-8"))
    case_ids = [case["id"] for case in data["cases"]]
    if len(case_ids) != len(set(case_ids)):
        raise ValueError("用例编号重复")
    for case in data["cases"]:
        evaluate_case(data, case)
    print(f"PASS: {len(case_ids)} 个普通资源使用规格案例。")
    print("仅验证离线参考模型；未验证应用实现、管理命令、并发或公共／初始授权入口。")


if __name__ == "__main__":
    main()
