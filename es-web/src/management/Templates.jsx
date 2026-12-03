/** 管理机构配置模板与应用入口。 */
import React, { useState } from "react";
import { query } from "../api";
import { Hierarchy } from "../components/Hierarchy";
import { Notice } from "../ui";
import { useIdempotentPost } from "../useIdempotentPost";
import { useResource } from "../useResource";
import { levels } from "./spaceLevels";

const labels = {
  LEVEL_MANAGE: "管理组织与人员", EXAM_ORGANIZE: "组织考试", QUIZ_ASSIGN: "布置课堂小测", QUESTION_MAINTAIN: "维护题目",
  PAPER_ASSEMBLE: "组卷", GRADE: "阅卷", SELF_LEARN: "允许自测", AI_USE: "允许使用机构 AI",
};

export function Templates({ base, call, context, root, view, refresh, busy, contextName }) {
  const path = base + "/configuration-templates";
  const resource = useResource(call, path + query({ contextNodeId: context }));
  const apply = useIdempotentPost(call);
  const [selected, setSelected] = useState("");
  const [branchName, setBranchName] = useState("");
  const [includeSpaces, setIncludeSpaces] = useState(false);
  const choices = resource.data || [];
  const choice = choices.find(({ plan }) => plan.id === selected);
  const plan = choice?.plan;
  const structure = Boolean(plan?.nodes.length);
  const grantsGradingManagement = plan?.roles.some(({ capabilities }) =>
    capabilities.includes("LEVEL_MANAGE") && capabilities.includes("GRADE"));
  const hasManager = plan?.roles.some(({ capabilities }) => capabilities.includes("LEVEL_MANAGE"));
  const index = new Map(plan?.nodes.map((node) => [node.key, node]));

  function destination(key) {
    const parts = [];
    while (index.has(key)) {
      const node = index.get(key);
      parts.unshift(node.parent === "scope" ? branchName.trim() || node.name : node.name);
      key = node.parent;
    }
    return parts.join(" / ") || contextName;
  }

  function applySelected(event) {
    event.preventDefault();
    if (!choice?.allowed || busy) return;
    if (!window.confirm(`在「${contextName}」下应用「${plan.name}」？`)) return;
    refresh(() => apply(path, {
      contextNodeId: context,
      templateId: plan.id,
      branchName: structure && branchName.trim() ? branchName.trim() : null,
      includeSpaces: root && structure && includeSpaces,
      revision: view.policyRevision,
    }));
  }

  return <form className="platform-card question-fields" onSubmit={applySelected}>
    <h2>推荐配置</h2>
    <p>选择组织架构或单个身份。应用前可核对会新增的单位、功能权限和空间档位。新增身份可从「身份与权限」页任命。</p>
    <Notice error>{resource.error}</Notice>
    {resource.loading && <p role="status">正在读取推荐配置…</p>}
    {resource.error && <button type="button" className="secondary" onClick={resource.retry}>重试</button>}
    {choices.length > 0 && <label>选择模板<select value={selected} disabled={busy} onChange={(event) => {
      setSelected(event.target.value);
      setBranchName("");
      setIncludeSpaces(false);
    }}>
      <option value="">请选择</option>
      <optgroup label="机构划分">{choices.filter(({ plan }) => plan.nodes.length).map(({ plan }) =>
        <option key={plan.id} value={plan.id}>{plan.name}</option>)}</optgroup>
      <optgroup label="常用身份">{choices.filter(({ plan }) => !plan.nodes.length).map(({ plan }) =>
        <option key={plan.id} value={plan.id}>{plan.name}</option>)}</optgroup>
    </select></label>}
    {plan && <>
      <Notice error>{choice.reason}</Notice>
      {grantsGradingManagement && <p>此模板的管理员可以在管理范围内配置阅卷权限、任命阅卷助教。管理员本人也可成为阅卷候选人，实际批卷仍需考试负责人分派。</p>}
      {hasManager && !grantsGradingManagement && <p>此模板的管理员可以管理组织与人员。阅卷身份的授权和任命由同时持有阅卷权限的上级管理员处理。</p>}
      {structure && <section className="question-subcard question-fields">
        <h3>将新增的单位</h3>
        <label>新分支名称<input maxLength={100} disabled={busy} value={branchName}
          placeholder={plan.nodes[0].name} onChange={(event) => setBranchName(event.target.value)} /></label>
        <Hierarchy key={plan.id} label="组织架构预览" openDepth={Infinity} nodes={[
          { id: "scope", label: contextName, detail: "当前管理范围" },
          ...plan.nodes.map((node) => ({
            id: node.key, parentId: node.parent,
            label: node.parent === "scope" ? branchName.trim() || node.name : node.name,
          })),
        ]} />
      </section>}
      <div className="table-scroll">
        <table>
          <thead><tr><th>单位</th><th>身份</th><th>功能权限</th><th>推荐空间档位</th></tr></thead>
          <tbody>{plan.roles.map((role) => <tr key={role.node + ":" + role.name}>
            <td>{destination(role.node)}</td><td>{role.name}</td><td>{role.capabilities.map((code) => labels[code]).join("、")}</td>
            <td>{Object.entries(role.spaces).map(([space, level]) => `${plan.spaces[space]} · ${levels[level]}`).join("、") || "无"}</td>
          </tr>)}</tbody>
        </table>
      </div>
      {root && structure && <label className="exam-coordinate"><input type="checkbox" checked={includeSpaces} disabled={busy}
        onChange={(event) => setIncludeSpaces(event.target.checked)} />同时创建三个推荐私有空间并配置上表档位</label>}
      {(!root || !structure || !includeSpaces) && <small>表中空间档位可在「身份与权限」按需设置。</small>}
      {plan.roles.some((role) => role.capabilities.includes("SELF_LEARN")) && <small>启用练习和自测还需配置机构自测期限。</small>}
      <div className="platform-actions"><button className="primary" disabled={busy || !choice.allowed}>应用推荐配置</button></div>
    </>}
  </form>;
}
