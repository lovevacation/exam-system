/** 处理整卷导入与导出。 */
import React, { useEffect, useState } from "react";
import { query } from "../api";
import { Dialog, Notice } from "../ui";

export function PaperTransfer({ path, call, busy, error, transfer, close }) {
  const [page, setPage] = useState(null);
  const [cursor, setCursor] = useState("");
  const [memberId, select] = useState("");
  const [failure, setFailure] = useState("");

  useEffect(() => {
    const controller = new AbortController();
    setPage(null);
    setFailure("");
    call(path + "/transfer-candidates" + query({ after: cursor, limit: 20 }), { signal: controller.signal })
      .then((data) => { if (!controller.signal.aborted) setPage(data); })
      .catch((e) => { if (!controller.signal.aborted) setFailure(e.message); });
    return () => controller.abort();
  }, [call, cursor, path]);

  return (
    <Dialog title="转交试卷" close={close}>
      <form className="space-dialog-form" onSubmit={(event) => {
        event.preventDefault();
        if (window.confirm("转交后，试卷和历史快照将由接收人管理。确定转交？")) transfer(memberId);
      }}>
        <Notice error>{error || failure}</Notice>
        <label>接收人员<select value={memberId} disabled={busy || !page?.items.length} required onChange={(event) => select(event.target.value)}>
          <option value="">请选择</option>
          {page?.items.map((person) => <option key={person.id} value={person.id}>{person.name}</option>)}
        </select></label>
        {page?.items.length === 0 && <p>当前页没有具备组卷资格的接收者。</p>}
        {!page && !failure && <p role="status">正在读取接收人员…</p>}
        <div className="platform-actions">
          {cursor && <button className="secondary" type="button" disabled={busy} onClick={() => { select(""); setCursor(""); }}>返回首页</button>}
          {page?.nextCursor && <button className="secondary" type="button" disabled={busy} onClick={() => { select(""); setCursor(page.nextCursor); }}>下一页人员</button>}
          <button className="primary" disabled={busy || !memberId}>确认转交</button>
        </div>
      </form>
    </Dialog>
  );
}
