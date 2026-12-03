/** 按管理上下文分页显示机构审计及请求编号。 */
import React from "react";
import { useEffect, useState } from "react";
import { instant, query } from "../api";
import { Notice } from "../ui";
import { Editor } from "./forms";

export function Audit({ view, context, base, call, busy, root, write }) {
  const [audit, setAudit] = useState(null);
  const [offset, setOffset] = useState(0);
  const [error, setError] = useState("");
  const perPage = 20;
  const byAccount = new Map(view.members.filter((item) => item.accountId).map((item) => [item.accountId, item.name]));
  const names = new Map([...view.nodes, ...view.roles, ...view.members].map((item) => [item.id, item.name]));

  useEffect(() => {
    const controller = new AbortController();
    setError("");
    setAudit(null);
    call(base + "/audit-events" + query({ contextNodeId: context, limit: perPage, offset }), {
      signal: controller.signal,
    }).then((list) => { if (!controller.signal.aborted) setAudit(list); })
      .catch((e) => { if (!controller.signal.aborted) setError(e.message); });
    return () => controller.abort();
  }, [base, call, context, offset, view.policyRevision]);

  return (
    <>
      {root && <div className="management-forms">
        <Editor title="自测有效期限" key={view.policyRevision} busy={busy} action={(data) => write("PUT", "/learning-policy", {
          revision: view.policyRevision,
          sessionSeconds: Number(data.get("session")),
          scoreSeconds: Number(data.get("score")),
        })}>
          <label>作答及反馈期限（秒）<input name="session" type="number" min={1} max={86400} defaultValue={view.learningPolicy?.sessionSeconds} required /></label>
          <label>成绩期限（秒）<input name="score" type="number" min={1} max={31536000} defaultValue={view.learningPolicy?.scoreSeconds} required /></label>
        </Editor>
      </div>}
      <section className="platform-card">
        <h2>操作审计</h2>
        <Notice error>{error}</Notice>
        {!audit && !error && <p role="status">正在读取审计记录…</p>}
        {audit?.length === 0 && <p>本页没有记录。</p>}
        {audit?.length > 0 && <div className="table-scroll">
          <table>
            <thead><tr><th>时间</th><th>操作者</th><th>操作</th><th>目标</th><th>请求编号</th></tr></thead>
            <tbody>{audit.map((item) => <tr key={item.id}>
              <td>{new Date(instant(item.occurredAt)).toLocaleString("zh-CN")}</td>
              <td>{byAccount.get(item.actorAccountId) || "平台或历史账号"}</td>
              <td><code>{item.action}</code></td>
              <td>{names.get(item.targetId) || "系统记录"}</td>
              <td><code>{item.requestId || "—"}</code></td>
            </tr>)}</tbody>
          </table>
        </div>}
        <div className="platform-actions">
          <button className="secondary" disabled={!offset || !audit} onClick={() => setOffset(offset - perPage)}>上一页</button>
          <button className="secondary" disabled={audit?.length !== perPage} onClick={() => setOffset(offset + perPage)}>下一页</button>
        </div>
      </section>
    </>
  );
}
