"""v0.7 配置写入的离线参考模型。不是应用服务或数据库事务实现。

两种权限事实独立保存；复用同一命令校验流程，不借用个人使用权。
"""
from copy import deepcopy

from group_governance_spec import in_scope, path, validate as validate_governance

DUTIES = {"CAPABILITY": "CONFIGURE_GROUP_CAPABILITY", "SPACE": "CONFIGURE_RESOURCE_ACCESS"}
TABLES = {"CAPABILITY": "capability_entries", "SPACE": "space_entries"}
EFFECTS = {"ALLOW", "NONE", "INHERIT_GROUP"}


def validate(state):
    validate_governance(state)
    for kind, table in TABLES.items():
        for key, row in state[table].items():
            group, *suffix = key
            if len(key) != (2 if kind == "CAPABILITY" else 3):
                raise ValueError("配置键形状错误")
            org = state["groups"][group]["org"]
            if row[0] not in EFFECTS or type(row[1]) is not bool:
                raise ValueError("配置值无效")
            if suffix[-1] not in state["actions"][kind]:
                raise ValueError("不支持的动作")
            if kind == "SPACE":
                space = state["spaces"][suffix[0]]
                if space["org"] != org:
                    raise ValueError("空间配置跨组织")


def group_use(state, kind, group, action, space=None):
    suffix = (action,) if kind == "CAPABILITY" else (space, action)
    for ancestor in path(group, state["groups"]):
        row = state[TABLES[kind]].get((ancestor, *suffix))
        if row and row[0] != "INHERIT_GROUP":
            return row[0] == "ALLOW"
    return False


def member_use(state, kind, member, org, action, space=None):
    """只算普通成员使用，不替代带目标解析／公开短路的资源读取接口。"""
    if org not in state["identities"].get(member, []):
        return False
    if kind == "SPACE" and (not state["spaces"][space]["active"] or state["spaces"][space]["org"] != org):
        return False
    groups = [g for g in state["memberships"].get(member, []) if state["groups"][g]["org"] == org]
    leaves = [g for g in groups if not any(g != h and in_scope(h, g, state["groups"]) for h in groups)]
    return any(group_use(state, kind, g, action, space) for g in leaves)


def authorize(state, request, change):
    """每项绑定明确来源任命；不使用本批刚写入的权限。"""
    kind = change["kind"]
    if kind not in TABLES:
        raise ValueError("未知配置类型")
    org, actor = request["org"], request["actor"]
    group, action = change["group"], change["action"]
    if org not in state["identities"].get(actor, []):
        raise PermissionError("无有效组织身份")
    if state["groups"].get(group, {}).get("org") != org:
        raise PermissionError("目标组无效或跨组织")
    if action not in state["actions"][kind]:
        raise PermissionError("不支持的动作")
    suffix = (action,)
    if kind == "SPACE":
        space = state["spaces"].get(change.get("space"))
        if not space or not space["active"] or space["org"] != org:
            raise PermissionError("空间无效或跨组织")
        suffix = (change["space"], action)
    elif "space" in change:
        raise ValueError("业务资格不能带空间")
    appointment = next((a for a in state["appointments"] if a["id"] == change["appointment"]), None)
    if not appointment or not appointment["active"] or appointment["holder"] != actor or appointment["org"] != org:
        raise PermissionError("来源任命无效")
    source = appointment["group"]
    if DUTIES[kind] not in appointment["operations"] or not in_scope(group, source, state["groups"]):
        raise PermissionError("同一任命缺少职责或范围")
    row = state[TABLES[kind]].get((source, *suffix))
    if not row or not row[1]:
        raise PermissionError("来源组缺少对应本地管理资格")
    # 故意不检查 source 使用值：完整管理资格支持直接下派。
    if change["operation"] == "PUT":
        if change["effect"] not in EFFECTS or type(change["admin_manage"]) is not bool:
            raise ValueError("配置值无效")
    elif change["operation"] != "DELETE":
        raise ValueError("未知配置操作")
    return TABLES[kind], (group, *suffix)


def execute_batch(state, request):
    """失败保持原输入；所有依据取前状态，成功返回带新版本的完整副本。"""
    validate(state)
    if request["expected_revision"] != state["revision"]:
        raise ValueError("状态版本已变化")
    if not request["changes"]:
        raise ValueError("空命令")
    targets = [authorize(state, request, change) for change in request["changes"]]
    if len(targets) != len(set(targets)):
        raise ValueError("批量同键重复")
    result = deepcopy(state)
    for (table, key), change in zip(targets, request["changes"]):
        if change["operation"] == "DELETE":
            result[table].pop(key, None)
        else:
            result[table][key] = (change["effect"], change["admin_manage"])
    validate(result)
    result["revision"] += 1
    return result
