/** 管理成员及其层级归属和状态。 */
import React from "react";
import { useState } from "react";
import { id } from "../api";
import { Editor, Selector } from "./forms";

const categories = { STUDENT: "学生", STAFF: "职员", OTHER: "其他" };

export function People({ view, nodes, nodeText, write, busy, root }) {
  const [memberId, setMemberId] = useState("");
  const member = view.members.find((item) => item.id === memberId);
  const current = view.affiliations.filter((item) => item.memberId === memberId && item.active);
  const personText = (item) => item.name + (item.active ? "" : "（已停用）");
  return (
    <>
      <div className="management-forms">
        <Editor title="新增人员" label="绑定账号" busy={busy} action={(data) => write("POST", "/members/by-login", {
          login: data.get("login"), name: data.get("name"),
        })}>
          <label>已有账号的登录名<input name="login" required maxLength={200} autoComplete="off" /></label>
          <label>机构内姓名<input name="name" required maxLength={200} /></label>
        </Editor>
        <Editor title="人员归属" busy={busy} action={(data) => write("PUT",
          "/nodes/" + id(data.get("node")) + "/members/" + id(data.get("member")) +
          "/categories/" + data.get("category"), { assigned: data.get("assigned") === "true" })}>
          <Selector name="member" label="人员" items={view.members.filter((item) => item.active)} text={personText} />
          <Selector name="node" label="所属单位" items={nodes} text={nodeText} />
          <label>归属类别<select name="category">{Object.entries(categories).map(([key, text]) =>
            <option key={key} value={key}>{text}</option>)}</select></label>
          <label>操作<select name="assigned"><option value="true">加入</option><option value="false">移除</option></select></label>
        </Editor>
      </div>
      <section className="platform-card">
        <h2>人员名册</h2>
        <Selector label="查看人员" items={view.members} value={memberId} onChange={setMemberId} text={personText} />
        {member && (
          <>
            <p>{member.active ? "有效" : "已停用"} · {member.accountId ? "账号已绑定" : "账号未绑定"}</p>
            <ul>
              {current.map((item) => (
                <li key={item.nodeId + item.category}>
                  {nodeText(view.nodes.find((node) => node.id === item.nodeId))} · {categories[item.category]}
                </li>
              ))}
            </ul>
            {!current.length && <p>尚未加入任何单位。</p>}
            {root && member.accountId && (
              <div className="platform-actions">
                <button className="secondary" disabled={busy} onClick={() => write("PUT", "/members/" + id(member.id) + "/state", {
                  action: member.active ? "DISABLE" : "ENABLE", revision: view.policyRevision,
                }, member.active ? "停用此人员？" : null)}>
                  {member.active ? "停用" : "恢复"}
                </button>
                <button className="secondary" disabled={busy} onClick={() => write("PUT", "/members/" + id(member.id) + "/state", {
                  action: "UNBIND", revision: view.policyRevision,
                }, "解除此人员的账号绑定？")}>解除绑定</button>
              </div>
            )}
          </>
        )}
      </section>
    </>
  );
}
