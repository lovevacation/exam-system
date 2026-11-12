"""v0.6 文档离线规格：组业务能力与空间使用；不导入项目实现。

校验默认人员继承、分支 OR、本地管理值、空间定位和公开 READ。
本地管理 bool 不等于完整配置资格；不实现管理写入、业务状态或事务。
"""
from copy import deepcopy
import json
from pathlib import Path


def path_to_root(node, parents):
    result = []
    while node is not None:
        if node not in parents or node in result:
            raise ValueError("无效父引用或结构成环")
        result.append(node)
        node = parents[node]
    return result


def resolve_group_use(group, entries, key_suffix, parents):
    """共用递归模式；两类条目仍分别持有，不混成一个权限事实表。"""
    if group is None:
        return False, []
    row = entries.get((group, *key_suffix))
    effect = row[0] if row else "ABSENT"
    trace = [[group, effect]]
    if effect in {"ALLOW", "NONE"}:
        return effect == "ALLOW", trace
    value, rest = resolve_group_use(parents[group], entries, key_suffix, parents)
    return value, trace + rest


def evaluate_case(base, case):
    state = deepcopy(base)
    state["group_parents"].update(case.get("group_parent_changes", {}))
    for node, changes in case.get("node_changes", {}).items():
        state["nodes"][node].update(changes)
    for space, changes in case.get("space_changes", {}).items():
        state["spaces"][space].update(changes)
    parents = state["group_parents"]
    for group in parents:
        ancestors = path_to_root(group, parents)
        if any(state["group_orgs"][a] != state["group_orgs"][group] for a in ancestors):
            raise ValueError("人员树跨组织")
    node_parents = {node: info["parent"] for node, info in state["nodes"].items()}
    for node, info in state["nodes"].items():
        if info["space"] not in state["spaces"]:
            raise ValueError("未知空间")
        for ancestor in path_to_root(node, node_parents)[1:]:
            if state["nodes"][ancestor]["kind"] != "DIRECTORY":
                raise ValueError("分类父项不是目录")
            if state["nodes"][ancestor]["space"] != info["space"]:
                raise ValueError("分类父子跨空间")

    capability_entries = {}
    space_entries = {}
    for row in state["capability_entries"]:
        key = (row["group"], row["action"])
        if key in capability_entries:
            raise ValueError("业务资格同键重复")
        capability_entries[key] = (row["effect"], row["admin_manage"])
    for row in state["space_entries"]:
        key = (row["group"], row["space"], row["action"])
        if key in space_entries:
            raise ValueError("空间资格同键重复")
        space_entries[key] = (row["effect"], row["admin_manage"])
    for group, action, effect, manage in case.get("put_capability", []):
        capability_entries[(group, action)] = (effect, manage)
    for key in case.get("remove_capability", []):
        capability_entries.pop(tuple(key))
    for group, space, action, effect, manage in case.get("put_space", []):
        space_entries[(group, space, action)] = (effect, manage)
    for key in case.get("remove_space", []):
        space_entries.pop(tuple(key))
    for entries in (capability_entries, space_entries):
        for key, (effect, manage) in entries.items():
            if key[0] not in parents:
                raise ValueError("条目引用未知组")
            if effect not in {"ALLOW", "NONE", "INHERIT_GROUP"} or not isinstance(manage, bool):
                raise ValueError("条目值无效")
    for group, space, _ in space_entries:
        if state["group_orgs"][group] != state["spaces"][space]["org"]:
            raise ValueError("空间条目跨组织")

    org = case["org"]
    memberships = set(case["memberships"])
    for group in memberships:
        if state["group_orgs"].get(group) != org:
            raise ValueError("成员组织不匹配")
        if not set(path_to_root(group, parents)).issubset(memberships):
            raise ValueError("未持续保留祖先成员引用")
    frontier = sorted(g for g in memberships
                      if not any(g in path_to_root(other, parents)[1:] for other in memberships))
    before = deepcopy((capability_entries, space_entries))
    action = case["action"]
    branches = {}
    if case["kind"] == "CAPABILITY":
        entries = capability_entries
        suffix = (action,)
        result = False
        valid = True
    elif case["kind"] == "SPACE":
        entries = space_entries
        node = state["nodes"].get(case["ref"])
        space = state["spaces"].get(node["space"]) if node else None
        # 对象成立与可信绑定先检查；普通组织限制不能否决空间公开 READ。
        valid = bool(node and space and node["active"] and node["source_active"] and space["active"]
                     and action in node["actions"]
                     and case.get("claimed_space", node["space"]) == node["space"])
        public = valid and action == "READ" and space["public_read"]
        valid = valid and (public or space["org"] == org)
        suffix = (node["space"], action) if node else (None, action)
        result = bool(public)
    else:
        raise ValueError("未知规格类型")
    if valid and not result:
        branches = {g: resolve_group_use(g, entries, suffix, parents) for g in frontier}
        result = any(value for value, _trace in branches.values())
    if result != case["expected"] or frontier != case["frontier"]:
        raise AssertionError((case["id"], frontier, result, branches))
    for group, trace in case.get("trace", {}).items():
        if branches.get(group, (None, None))[1] != trace:
            raise AssertionError((case["id"], "人员继承路径错误", branches))
    for group, expected in case.get("local_manage", {}).items():
        row = entries.get((group, *suffix))
        actual = bool(row and row[1])
        if actual != expected:
            raise AssertionError((case["id"], "本地管理值不符合", group, actual))
    if before != (capability_entries, space_entries):
        raise AssertionError((case["id"], "使用求值改变了原始配置"))


def main():
    model_dir = Path(__file__).resolve().parents[1] / "model"
    data = json.loads((model_dir / "权限读取用例.json").read_text(encoding="utf-8"))
    ids = [case["id"] for case in data["cases"]]
    if len(ids) != len(set(ids)):
        raise ValueError("重复用例编号")
    for case in data["cases"]:
        evaluate_case(data, case)
    index = json.loads((model_dir / "多目录映射读取用例.json").read_text(encoding="utf-8"))
    if not set(index["case_ids"]).issubset(ids):
        raise ValueError("多映射案例索引失效")
    for kind in ("CAPABILITY", "SPACE"):
        count = sum(case["kind"] == kind for case in data["cases"])
        print(f"PASS: {count} 个 {kind} 使用规格案例。")
    print("仅离线求值；本地管理值核对不等于配置写入授权，未验证应用、业务状态、并发或事务。")


if __name__ == "__main__":
    main()
