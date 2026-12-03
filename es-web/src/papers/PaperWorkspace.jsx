/** 在试卷列表与组卷编辑会话之间切换。 */
import React, { useEffect, useState } from "react";
import { FileStack, Plus } from "lucide-react";
import { id, query } from "../api";
import { Notice } from "../ui";
import { useIdempotentPost } from "../useIdempotentPost";
import { PaperEditor } from "./PaperEditor";
import { paperStates } from "./model";

export function PaperWorkspace({ org, call, reportUnsaved }) {
  const base = "/organizations/" + id(org.id);
  const path = base + "/papers";
  const [opened, setOpened] = useState(null);
  const [spaces, setSpaces] = useState([]);
  const [titles, setTitles] = useState([]);
  const [cursor, setCursor] = useState(null);
  const [refresh, setRefresh] = useState(0);
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const createPaper = useIdempotentPost(call);

  useEffect(() => {
    const controller = new AbortController();
    const options = { signal: controller.signal };
    setError("");
    setLoading(true);
    async function readableSpaces() {
      const list = [];
      let after = "";
      do {
        const page = await call(base + "/spaces" + query({ after, limit: 100 }), options);
        list.push(...page.items.filter((record) => record.effectiveLevel > 0).map((record) => record.space));
        after = page.nextCursor;
      } while (after);
      return list;
    }
    Promise.all([readableSpaces(), call(path + "?limit=20", options)])
      .then(([available, page]) => {
        if (controller.signal.aborted) return;
        setSpaces(available);
        setTitles(page.items);
        setCursor(page.nextCursor);
      })
      .catch((failure) => { if (!controller.signal.aborted) setError(failure.message); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [base, call, path, refresh]);

  async function run(action) {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await action();
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  function close(notice = "") {
    setOpened(null);
    setMessage(notice);
    setRefresh((value) => value + 1);
  }

  function make(event) {
    event.preventDefault();
    const title = new FormData(event.currentTarget).get("title");
    run(async () => setOpened(await createPaper(path, { title })));
  }

  return (
    <div className="content management-content paper-workspace">
      <header className="page-heading">
        <div><h1><FileStack size={25} /> 组卷</h1><p>{org.name}</p></div>
      </header>
      <Notice error>{error}</Notice>
      <Notice>{message}</Notice>
      {opened ? <PaperEditor key={opened.id} initial={opened} {...{ org, base, call, spaces, close, reportUnsaved }} /> : (
        <div className="management-forms">
          <form className="platform-card" onSubmit={make}>
            <h2>新建试卷</h2>
            <label>试卷名称<input name="title" required maxLength={200} disabled={busy} /></label>
            <button className="primary" disabled={busy}><Plus size={17} /> 创建试卷</button>
          </form>
          <section className="platform-card">
            <h2>我的试卷</h2>
            {loading && <p role="status">正在读取试卷…</p>}
            {!loading && !error && titles.length === 0 && <p>暂无试卷。</p>}
            <ul className="space-records">
              {titles.map((paper) => <li key={paper.id}>
                <div><strong>{paper.title}</strong><small>{paperStates[paper.state]} · {paper.maxScore} 分</small></div>
                <button className="secondary" type="button" disabled={busy} onClick={() =>
                  run(async () => setOpened(await call(path + "/" + id(paper.id))))
                }>打开试卷</button>
              </li>)}
            </ul>
            {cursor && <button className="secondary" type="button" disabled={busy} onClick={() =>
              run(async () => {
                const page = await call(path + query({ after: cursor, limit: 20 }));
                setTitles((current) => [...current, ...page.items]);
                setCursor(page.nextCursor);
              })
            }>加载更多试卷</button>}
            {error && <button className="secondary" type="button" disabled={loading} onClick={() => setRefresh((value) => value + 1)}>重新读取</button>}
          </section>
        </div>
      )}
    </div>
  );
}
