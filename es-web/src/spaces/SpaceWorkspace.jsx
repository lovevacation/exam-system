/** 组织空间浏览、目录管理及设置入口。 */
import React, { useEffect, useState } from "react";
import { Layers } from "lucide-react";
import { id, query } from "../api";
import { Notice } from "../ui";
import { levels } from "../management/spaceLevels";
import { SpaceContents } from "./SpaceContents";
import { SpaceSettings } from "./SpaceSettings";

export function SpaceWorkspace({ org, call }) {
  const base = "/organizations/" + id(org.id);
  const [items, setItems] = useState([]);
  const [cursor, setCursor] = useState(null);
  const [selected, select] = useState("");
  const [refresh, setRefresh] = useState(0);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [writeError, setWriteError] = useState("");
  const [message, setMessage] = useState("");

  useEffect(() => {
    const controller = new AbortController();
    const options = { signal: controller.signal };
    setLoading(true);
    setError("");
    call(base + "/spaces?limit=50", options)
      .then(async (response) => {
        if (controller.signal.aborted) return;
        const visible = [...response.items];
        // On reload keep a selected space from a later page if access still exists.
        if (selected && !visible.some((item) => item.space.id === selected)) {
          try {
            visible.push(await call(base + "/spaces/" + id(selected), options));
          } catch (failure) {
            if (failure.status !== 403 && failure.status !== 404) throw failure;
          }
        }
        if (controller.signal.aborted) return;
        setItems(visible);
        setCursor(response.nextCursor);
      })
      .catch((failure) => { if (!controller.signal.aborted) setError(failure.message); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [base, call, refresh]);

  const current = items.find((item) => item.space.id === selected) || items[0];
  const sources = items.filter((item) => item.effectiveLevel === 3).map((item) => item.space);

  async function more() {
    setLoading(true);
    setError("");
    try {
      const page = await call(base + "/spaces" + query({ after: cursor, limit: 50 }));
      setItems((list) => {
        const existing = new Set(list.map((item) => item.space.id));
        return [...list, ...page.items.filter((item) => !existing.has(item.space.id))];
      });
      setCursor(page.nextCursor);
    } catch (failure) {
      setError(failure.message);
    } finally {
      setLoading(false);
    }
  }

  async function run(operation, done) {
    setBusy(true);
    setWriteError("");
    setMessage("");
    try {
      await operation();
      done?.();
      setMessage("已保存。");
      setRefresh((value) => value + 1);
    } catch (failure) {
      setWriteError(failure.message);
      if (failure.status === 403 || failure.status === 409) setRefresh((value) => value + 1);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="content management-content space-workspace">
      <header className="page-heading">
        <div><h1><Layers size={25} /> 空间工作区</h1><p>{org.name}</p></div>
        <div className="platform-actions">
          {items.length > 0 && <label>当前空间<select value={current.space.id} disabled={busy || loading} onChange={(event) => {
            select(event.target.value);
            setWriteError("");
            setMessage("");
          }}>
            {items.map(({ space, effectiveLevel, configuredLevel }) => <option value={space.id} key={space.id}>
              {space.name} · {space.status === "DISABLED" ? "已停用" : levels[effectiveLevel || configuredLevel]}
            </option>)}
          </select></label>}
          {cursor && <button className="secondary" disabled={loading || busy} onClick={more}>加载更多空间</button>}
        </div>
      </header>
      <Notice error>{error || writeError}</Notice>
      <Notice>{message}</Notice>
      {error && <button className="secondary" onClick={() => setRefresh((value) => value + 1)}>重新读取空间</button>}
      {loading && <p role="status">正在读取空间…</p>}
      {!loading && !error && !current && <Notice>暂无可访问的空间。</Notice>}
      {current && <>
        <section className="platform-card">
          <h2>{current.space.name}</h2>
          {current.space.description && <p>{current.space.description}</p>}
          {current.space.status === "DISABLED" && <Notice>空间已停用，恢复后可以读取和维护内容。</Notice>}
          {current.configuredLevel === 3 && <details>
            <summary>空间设置</summary>
            <SpaceSettings space={current.space} busy={busy || loading} {...{ call, base }} refresh={run} />
          </details>}
        </section>
        {current.effectiveLevel >= 1 && <SpaceContents
          key={current.space.id} item={current} {...{ base, call, sources, run, refresh, writeError }} busy={busy || loading} clearWriteError={() => setWriteError("")}
        />}
      </>}
    </div>
  );
}
