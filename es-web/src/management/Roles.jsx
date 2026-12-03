/** 维护角色及其授权关系。 */
import React from "react";
import { useEffect, useState } from "react";
import { id } from "../api";
import { Notice } from "../ui";
import { within } from "./scope";
import { levels } from "./spaceLevels";
import { Editor, Selector } from "./forms";

const capabilities = [
  ["LEVEL_MANAGE", "管理组织与人员"], ["EXAM_ORGANIZE", "组织考试"], ["QUIZ_ASSIGN", "布置课堂小测"],
  ["QUESTION_MAINTAIN", "维护题库"], ["PAPER_ASSEMBLE", "组卷"],
  ["GRADE", "阅卷"], ["SELF_LEARN", "允许自测"], ["AI_USE", "允许使用机构 AI"],
];
export function Roles({ view, nodes, nodeText, nodeIndex, roles, roleText, write, busy, call, base, spaces }) {
  const [capability, setCapability] = useState(capabilities[0][0]);
  const contextual = ["LEVEL_MANAGE", "EXAM_ORGANIZE", "QUIZ_ASSIGN"].includes(capability);
  const [nodeId, setNodeId] = useState("");
  const [roleId, setRoleId] = useState("");
  const [holders, setHolders] = useState(null);
  const [error, setError] = useState("");
  const role = roles.find((item) => item.id === roleId);
  const parentOptions = (targetNode, targetId) => view.roles.filter((item) =>
    item.id !== targetId && within(targetNode, item.nodeId, nodeIndex));
  const people = new Map(view.members.map((item) => [item.id, item.name]));

  useEffect(() => {
    setHolders(null);
    setError("");
    if (!role) return;
    const controller = new AbortController();
    call(base + "/roles/" + id(roleId) + "/members", { signal: controller.signal })
      .then((list) => { if (!controller.signal.aborted) setHolders(list); })
      .catch((e) => { if (!controller.signal.aborted) setError(e.message); });
    return () => controller.abort();
  }, [base, call, role, roleId, view.policyRevision]);

  return (
    <>
      <div className="management-forms">
        <Editor title="新建身份" busy={busy} action={(data) => write("POST", "/roles", {
          nodeId: data.get("node"), name: data.get("name"), parentRoleId: data.get("parent") || null,
        })}>
          <Selector label="所属单位" name="node" items={nodes} text={nodeText} value={nodeId} onChange={setNodeId} />
          <label>身份名称<input name="name" required maxLength={200} /></label>
          <Selector key={nodeId} label="继承身份" name="parent" items={parentOptions(nodeId)} text={roleText} optional />
        </Editor>
        <Editor title="身份任命" busy={busy} action={(data) => write("PUT",
          "/roles/" + id(data.get("role")) + "/members/" + id(data.get("member")), {
            assigned: data.get("assigned") === "true",
          })}>
          <Selector label="目标身份" name="role" items={roles} text={roleText} />
          <Selector label="有效人员" name="member" items={view.members.filter((item) => item.active)} />
          <label>操作<select name="assigned"><option value="true">任命</option><option value="false">撤销明确任命</option></select></label>
        </Editor>
        <Editor title="配置功能权限" busy={busy} action={(data) => write("PUT",
          "/roles/" + id(data.get("role")) + "/capabilities/" + data.get("code"), {
            allowed: data.get("allowed") === "inherit" ? null : data.get("allowed") === "true",
          })}>
          <Selector label="目标身份" name="role" items={roles} text={roleText} />
          <label>功能<select name="code" value={capability} onChange={(event) => setCapability(event.target.value)}>{capabilities.map(([key, text]) =>
            <option value={key} key={key}>{text}</option>)}</select></label>
          <label>配置<select name="allowed"><option value="true">允许</option><option value="false">关闭</option><option value="inherit">{contextual ? "删除本层授权" : "恢复继承"}</option></select></label>
          {contextual && <small>请在该身份所属的单位配置此权限。</small>}
        </Editor>
        <Editor title="配置空间档位" busy={busy} action={(data) => write("PUT",
          "/roles/" + id(data.get("role")) + "/spaces/" + id(data.get("space")), {
            level: data.get("level") === "inherit" ? null : Number(data.get("level")),
          })}>
          <Selector label="目标身份" name="role" items={roles} text={roleText} />
          <Selector label="空间" name="space" items={spaces} />
          <label>档位<select name="level">
            {levels.map((text, index) => <option key={text} value={index}>{text}</option>)}
            <option value="inherit">恢复继承</option>
          </select></label>
        </Editor>
      </div>
      <section className="platform-card">
        <h2>身份详情</h2>
        <Selector label="查看身份" items={roles} text={roleText} value={roleId} onChange={setRoleId} />
        <Notice error>{error}</Notice>
        {role && (
          <>
            <p>{role.enabled ? "已启用" : "已停用"} · {role.parentRoleId ? "继承 " + roleText(view.roles.find((item) => item.id === role.parentRoleId)) : "无父身份"}</p>
            {holders ? <ul>{holders.map((item) => <li key={item.memberId}>{people.get(item.memberId) || "人员已失效"}
              {item.explicit && " · 明确任命"}{item.inherited && " · 继承"}</li>)}</ul> : null}
            {holders?.length === 0 && <p>暂无人员持有该身份。</p>}
            <form key={role.id + view.policyRevision} onSubmit={(event) => {
              event.preventDefault();
              const data = new FormData(event.currentTarget);
              write("PUT", "/roles/" + id(roleId) + "/state", {
                parentRoleId: data.get("parent") || null, enabled: data.get("enabled") === "true",
                deleted: false, revision: view.policyRevision,
              });
            }}>
              <label>父身份<select name="parent" defaultValue={role.parentRoleId || ""}>
                <option value="">无</option>
                {parentOptions(role.nodeId, roleId).map((item) => <option key={item.id} value={item.id}>{roleText(item)}</option>)}
              </select></label>
              <label>身份状态<select name="enabled" defaultValue={String(role.enabled)}>
                <option value="true">启用</option><option value="false">停用</option>
              </select></label>
              <div className="platform-actions">
                <button className="primary" disabled={busy}>更新身份</button>
                <button className="secondary" disabled={busy} type="button" onClick={() => write("PUT", "/roles/" + id(roleId) + "/state", {
                  parentRoleId: role.parentRoleId, enabled: role.enabled, deleted: true, revision: view.policyRevision,
                }, "删除此身份？")}>删除身份</button>
              </div>
            </form>
          </>
        )}
      </section>
    </>
  );
}
