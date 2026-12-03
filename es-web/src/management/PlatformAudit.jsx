import React, { useEffect, useState } from "react";
import { instant, query } from "../api";
import { Notice } from "../ui";

const PAGE_SIZE = 20;

/** 平台管理员跨机构回查操作，使用请求编号定位网关和服务日志。 */
export function PlatformAudit({ call }) {
  const [offset, setOffset] = useState(0);
  const [refresh, setRefresh] = useState(0);
  const [events, setEvents] = useState(null);
  const [error, setError] = useState("");

  useEffect(() => {
    const controller = new AbortController();
    setEvents(null);
    setError("");
    call("/platform/audit-events" + query({ limit: PAGE_SIZE, offset }), {
      signal: controller.signal,
    }).then((items) => {
      if (!controller.signal.aborted) setEvents(items);
    }).catch((failure) => {
      if (!controller.signal.aborted) setError(failure.message);
    });
    return () => controller.abort();
  }, [call, offset, refresh]);

  return (
    <section className="platform-card">
      <h2>平台操作审计</h2>
      <button className="secondary" onClick={() => {
        setOffset(0);
        setRefresh((value) => value + 1);
      }}>刷新审计</button>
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
        <button className="secondary" disabled={!offset || !events} onClick={() => setOffset(offset - PAGE_SIZE)}>上一页</button>
        <button className="secondary" disabled={events?.length !== PAGE_SIZE} onClick={() => setOffset(offset + PAGE_SIZE)}>下一页</button>
      </div>
    </section>
  );
}
