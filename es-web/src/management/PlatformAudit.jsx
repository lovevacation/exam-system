import React from "react";
import { instant } from "../api";
import { Notice } from "../ui";
import { useAuditPages } from "./useAuditPages";

/** 平台管理员跨机构回查操作，使用请求编号定位网关和服务日志。 */
export function PlatformAudit({ call }) {
  const { rows: events, error, refresh, previous, next } = useAuditPages(call, "/platform/audit-events");

  return (
    <section className="platform-card">
      <h2>平台操作审计</h2>
      <button className="secondary" onClick={refresh}>刷新审计</button>
      <Notice error>{error}</Notice>
      {!events && !error && <p role="status">正在读取审计记录…</p>}
      {events?.length === 0 && <p>本页没有记录。</p>}
      {events?.length > 0 && <div className="table-scroll">
        <table>
          <thead><tr><th>时间</th><th>机构</th><th>操作者</th><th>操作</th><th>目标</th><th>请求编号</th></tr></thead>
          <tbody>{events.map((event) => <tr key={event.id}>
            <td>{new Date(instant(event.occurredAt)).toLocaleString("zh-CN")}</td>
            <td>{event.orgId || "平台"}</td>
            <td>{event.actorAccountId}</td>
            <td><code>{event.action}</code></td>
            <td>{event.targetId}</td>
            <td><code>{event.requestId || "—"}</code></td>
          </tr>)}</tbody>
        </table>
      </div>}
      <div className="platform-actions">
        <button className="secondary" disabled={!previous} onClick={previous}>上一页</button>
        <button className="secondary" disabled={!next} onClick={next}>下一页</button>
      </div>
    </section>
  );
}
