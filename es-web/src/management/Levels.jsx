import React, { useState } from "react";
import { id } from "../api";
import { Hierarchy } from "../components/Hierarchy";
import { within } from "./scope";
import { Editor, Selector } from "./forms";

const categories = { STUDENT: "学生", STAFF: "职员", OTHER: "其他" };

function NodePeople({ view, roles, node }) {
  const localRoles = new Map(roles.map((role) => [role.id, role.name]));
  const entries = new Map();
  function add(member, label) {
    if (!entries.has(member)) entries.set(member, []);
    entries.get(member).push(label);
  }
  for (const entry of view.affiliations || []) {
    if (entry.active && entry.nodeId === node.id) add(entry.memberId, categories[entry.category] || entry.category);
  }
  for (const item of view.assignments) {
    if (localRoles.has(item.roleId)) add(item.memberId, localRoles.get(item.roleId));
  }
  const members = view.members.filter((member) => entries.has(member.id));
  return <details className="question-subcard">
    <summary>直接归属与任命（{members.length} 人）</summary>
    {members.length === 0 ? <p>本层暂无直接归属或任命人员。</p> :
      <ul className="space-records">{members.map((member) => <li key={member.id}>
        <div><strong>{member.name}{!member.active && "（已停用）"}</strong>
          <small>{Array.from(new Set(entries.get(member.id))).join(" · ")}</small></div>
      </li>)}</ul>}
  </details>;
}

export function Levels({ view, nodes, nodeText, nodeIndex, context, contexts, setContext, write, busy }) {
  const [inspectedId, setInspectedId] = useState(context);
  const inspected = nodeIndex.get(inspectedId) || nodeIndex.get(context);
  if (!inspected) return null;
  const inScope = within(inspected.id, context, nodeIndex);
  const localContexts = new Set(contexts.map((node) => node.id));
  const localRoles = view.roles.filter((role) => role.nodeId === inspected.id);
  const childCount = view.nodes.filter((node) => node.parentId === inspected.id).length;
  const tree = view.nodes.map((node) => ({
    ...node,
    label: node.name,
    detail: node.id === context ? "当前操作层级" : localContexts.has(node.id) ? "可作为操作层级" : undefined,
  }));

  return (
    <div className="hierarchy-workspace">
      <section className="platform-card hierarchy-panel">
        <h2>机构树</h2>
        <Hierarchy label="机构层级" nodes={tree} selected={inspected.id} onSelect={setInspectedId} />
      </section>
      <div className="question-fields">
        <section className="platform-card question-fields">
          <h2>{inspected.name}</h2>
          <p>{nodeText(inspected)}</p>
          <p>当前操作层级 · {nodeText(nodeIndex.get(context))}</p>
          {inspected.id !== context && localContexts.has(inspected.id) &&
            <button className="secondary" type="button" disabled={busy}
              onClick={() => setContext(inspected.id)}>切换为操作层级</button>}
          {inScope ? <>
            <p>直接下级 {childCount} 个 · 本层身份 {localRoles.length} 个</p>
            <NodePeople {...{ view }} roles={localRoles} node={inspected} />
            <details className="question-subcard">
              <summary>本层身份（{localRoles.length}）</summary>
              {localRoles.length === 0 ? <p>本层暂无身份。</p> :
                <ul>{localRoles.map((role) => <li key={role.id}>{role.name}{!role.enabled && "（已停用）"}</li>)}</ul>}
            </details>
          </> : <p>此节点位于当前操作范围之外。</p>}
        </section>
        {inScope && <div className="management-forms" key={inspected.id}>
          <Editor title="新建下级" busy={busy} action={(data) => write("POST", "/nodes", {
            parentId: inspected.id, name: data.get("name"),
          })}>
            <p>上级层级 · {inspected.name}</p>
            <label>层级名称<input name="name" required maxLength={200} /></label>
          </Editor>
          {inspected.id !== context && <Editor title="移动层级" busy={busy} action={(data) =>
            write("PUT", "/nodes/" + id(inspected.id) + "/state", {
              parentId: data.get("parent"), deleted: false, revision: view.policyRevision,
            })}>
            <Selector label="移动至" name="parent"
              items={nodes.filter((item) => !within(item.id, inspected.id, nodeIndex) && item.id !== inspected.parentId)} text={nodeText} />
            <button className="secondary" type="button" disabled={busy} onClick={() =>
              write("PUT", "/nodes/" + id(inspected.id) + "/state", {
                parentId: inspected.parentId, deleted: true, revision: view.policyRevision,
              }, `删除层级「${inspected.name}」？`)}>删除层级</button>
          </Editor>}
        </div>}
      </div>
    </div>
  );
}
