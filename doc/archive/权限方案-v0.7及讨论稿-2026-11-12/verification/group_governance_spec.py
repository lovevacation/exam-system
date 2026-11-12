"""文档用人员组参考规格；不导入应用代码或资源权限判定器。

v0.7：覆盖任命动作与范围、根保护、不超授、本地候选及成员／任命变更。
不实现组迁移／撤销的持久化、资源 ACL 写入、并发或最高入口。
"""

from copy import deepcopy
import json
from pathlib import Path


CREATE = "CREATE_CHILD_GROUP"
ALLOCATE = "ALLOCATE_CHILD_MEMBER"
ADMIN = "MANAGE_GROUP_ADMIN"
MOVE = "RESTRUCTURE_CHILD_GROUP"
DISSOLVE = "DISSOLVE_CHILD_GROUP"
CONFIGURE = "CONFIGURE_RESOURCE_ACCESS"
CAPABILITY = "CONFIGURE_GROUP_CAPABILITY"
OPERATIONS = {CREATE, ALLOCATE, ADMIN, MOVE, DISSOLVE, CONFIGURE, CAPABILITY}


def path(group, groups):
    result = []
    while group is not None:
        if group not in groups or group in result:
            raise ValueError("未知组或成环")
        result.append(group)
        group = groups[group]["parent"]
    return result


def in_scope(group, anchor, groups, strict=False):
    return anchor in path(group, groups)[1 if strict else 0:]


def requirements(command, state):
    # 场景 command 是可信命令展开；并非示范可让客户端提供管辖范围或额外动作。
    # 移动／撤销这里只核对列明的资格，不验证或实施完整结构处置方案。
    groups = state["groups"]
    operation = command["operation"]
    if operation not in OPERATIONS:
        raise ValueError("不是人员组内部动作")
    needed = {operation}
    roots = []
    grants = set()
    affected = []
    target = command["group"]
    if operation in {CREATE, CONFIGURE, CAPABILITY}:
        # CONFIGURE 这里只表示任命职责；对应业务／空间条目和配置命令不在此程序执行范围。
        nodes = [target]
    elif operation == ALLOCATE:
        parent = groups[target]["parent"]
        if parent is None:
            return None
        nodes = [parent]
        member = command["member"]
        if command["mode"] == "ADD":
            if parent not in state["memberships"].get(member, []):
                return None
        elif command["mode"] in {"REMOVE", "TRANSFER"}:
            affected = [a for a in state["appointments"]
                        if a["active"] and a["holder"] == member
                        and in_scope(a["group"], target, groups)]
            if affected:
                needed.add(ADMIN)
                roots = [a["group"] for a in affected if a["root"]]
            if command["mode"] == "TRANSFER":
                destination = command["destination"]
                destination_parent = groups[destination]["parent"]
                if destination_parent is None:
                    return None
                nodes.append(destination_parent)
                if destination_parent not in state["memberships"].get(member, []):
                    return None
        else:
            raise ValueError("未知人员划分方式")
    elif operation == ADMIN:
        if command.get("mode") not in {None, "NEW", "END", "UPDATE"}:
            raise ValueError("未知任命操作")
        if command.get("mode") == "NEW":
            if any(a["id"] == command["appointment"] for a in state["appointments"]):
                return None
            if command["org"] not in state["identities"].get(command["member"], []):
                return None
            return [target], needed, ([target] if command.get("new_root") else []), set(command["new_operations"]), []
        appointment = next(a for a in state["appointments"]
                           if a["id"] == command["appointment"])
        if not appointment["active"]:
            return None
        if target != appointment["group"]:
            raise ValueError("目标任命与组不匹配")
        nodes = [target]
        if appointment["root"] or command.get("new_root", False):
            roots = [target]
        grants = set(command.get("new_operations", appointment["operations"]))
        grants -= set(appointment["operations"])
    else:
        parent = groups[target]["parent"]
        if parent is None:
            return None
        nodes = [parent] + command.get("destinations", [])
        needed.update(command.get("additional_operations", []))
    return nodes, needed, roots, grants, affected


def decide(command, state):
    req = requirements(command, state)
    if req is None:
        return False
    nodes, needed, protected_roots, grants, _affected = req
    org = command["org"]
    actor = command["actor"]
    if org not in state["identities"].get(actor, []):
        return False
    if any(state["groups"][node]["org"] != org for node in nodes):
        return False
    if state["groups"][command["group"]]["org"] != org:
        return False
    for a in state["appointments"]:
        if not a["active"] or a["holder"] != actor or a["org"] != org:
            continue
        if state["groups"][a["group"]]["org"] != org:
            continue
        if not needed.issubset(a["operations"]) or not grants.issubset(a["operations"]):
            continue
        if not all(in_scope(n, a["group"], state["groups"]) for n in nodes):
            continue
        if not all(in_scope(n, a["group"], state["groups"], strict=True)
                   for n in protected_roots):
            continue
        if command.get("mode") == "NEW":
            candidate = command["member"]
            local_member = a["group"] in state["memberships"].get(candidate, [])
            local_admin = any(b["active"] and b["org"] == org and b["holder"] == candidate
                              and in_scope(b["group"], a["group"], state["groups"])
                              for b in state["appointments"])
            if not (local_member or local_admin):
                continue
        return True
    return False


def apply_supported_transition(command, state):
    """成员新增／清出／调动及任命建立／调整／结束；不修改传入状态。"""
    result = deepcopy(state)
    if command["operation"] == ALLOCATE:
        member = command["member"]
        group = command["group"]
        if command["mode"] in {"REMOVE", "TRANSFER"}:
            result["memberships"][member] = [g for g in state["memberships"].get(member, [])
                                              if not in_scope(g, group, state["groups"])]
            for a in result["appointments"]:
                if a["holder"] == member and in_scope(a["group"], group, state["groups"]):
                    a["active"] = False
        if command["mode"] in {"ADD", "TRANSFER"}:
            target = command["destination"] if command["mode"] == "TRANSFER" else group
            result["memberships"][member] = sorted(set(result["memberships"].get(member, []))
                                                    | set(path(target, result["groups"])))
    elif command["operation"] == ADMIN:
        if command.get("mode") == "NEW":
            result["appointments"].append({
                "id": command["appointment"], "holder": command["member"],
                "group": command["group"], "org": command["org"],
                "operations": list(command["new_operations"]), "root": command.get("new_root", False),
                "active": True,
            })
        else:
            appointment = next(a for a in result["appointments"] if a["id"] == command["appointment"])
            if command.get("mode") == "END":
                appointment["active"] = False
            else:
                appointment["operations"] = list(command.get("new_operations", appointment["operations"]))
                appointment["root"] = command.get("new_root", appointment["root"])
    else:
        raise ValueError("此转换不在执行范围")
    return result


def execute(command, state):
    """完整前状态鉴权和后状态校验；只支持上面的已实现转换。"""
    validate(state)
    if not decide(command, state):
        raise PermissionError("人员操作无完整依据")
    result = apply_supported_transition(command, state)
    validate(result)
    return result


def validate(state):
    for group, info in state["groups"].items():
        ancestors = path(group, state["groups"])
        if any(state["groups"][g]["org"] != info["org"] for g in ancestors):
            raise ValueError("人员树跨组织")
    for member, memberships in state["memberships"].items():
        if len(memberships) != len(set(memberships)):
            raise ValueError("重复成员引用")
        for group in memberships:
            if not set(path(group, state["groups"])).issubset(memberships):
                raise ValueError("不满足成员祖先包含")
            if state["groups"][group]["org"] not in state["identities"][member]:
                raise ValueError("成员组织身份无效")
    ids = [a["id"] for a in state["appointments"]]
    if len(ids) != len(set(ids)):
        raise ValueError("重复任命标识")
    for a in state["appointments"]:
        if not set(a["operations"]).issubset(OPERATIONS):
            raise ValueError("未知人员组动作")
        if a["org"] not in state["identities"].get(a["holder"], []):
            raise ValueError("任命持有人无组织身份")
        if state["groups"][a["group"]]["org"] != a["org"]:
            raise ValueError("任命组织不匹配")
        # v0.7 允许成员与任命重合；两者仍分别提供使用和治理资格。


def main():
    fixture = Path(__file__).resolve().parents[1] / "model" / "人员组权限用例.json"
    data = json.loads(fixture.read_text(encoding="utf-8"))
    ids = [c["id"] for c in data["cases"]]
    if len(ids) != len(set(ids)):
        raise ValueError("重复用例编号")
    for case in data["cases"]:
        state = deepcopy(data["state"])
        for appointment_id, changes in case.get("appointment_changes", {}).items():
            next(a for a in state["appointments"] if a["id"] == appointment_id).update(changes)
        validate(state)
        before = deepcopy(state)
        allowed = decide(case["command"], state)
        if allowed != case["expected"] or state != before:
            raise AssertionError((case["id"], "判定不符或读取改变输入", allowed))
        after = None
        if allowed and case["command"]["operation"] in {ALLOCATE, ADMIN}:
            after = execute(case["command"], state)
            if state != before:
                raise AssertionError((case["id"], "转换修改了输入状态"))
        if "after" in case:
            if not allowed:
                raise AssertionError("无权命令不能实施转换")
            expected = case["after"]
            member = case["command"].get("member")
            if "memberships" in expected and sorted(after["memberships"][member]) != sorted(expected["memberships"]):
                raise AssertionError((case["id"], "移出范围不符"))
            for appointment_id, active in expected.get("appointments", {}).items():
                actual = next(a["active"] for a in after["appointments"] if a["id"] == appointment_id)
                if actual != active:
                    raise AssertionError((case["id"], "任命清理不符", appointment_id))
    for case in data.get("invariant_cases", []):
        state = deepcopy(data["state"])
        for member, additions in case["membership_additions"].items():
            state["memberships"].setdefault(member, []).extend(additions)
        try:
            validate(state)
        except ValueError as error:
            if str(error) != case.get("expected_error"):
                raise AssertionError((case["id"], "错误类型不符", str(error))) from error
        else:
            if "expected_error" in case:
                raise AssertionError((case["id"], "非法状态被接受"))
    print(f"PASS: {len(ids)} 个人员组权限参考案例。")
    print(f"PASS: {len(data.get('invariant_cases', []))} 个成员／任命状态案例。")
    print("范围：动作／管辖／根保护／授出上限；允许的成员和任命命令校验后状态，选定案例核对具体结果。")
    print("未验证应用实现、结构迁移提交、资源配置写入、并发或开放入口。")


if __name__ == "__main__":
    main()
