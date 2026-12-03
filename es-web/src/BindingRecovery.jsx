/** 展示历史成员绑定并提交恢复申请。 */
import React, { useState } from "react";
import { ArrowLeft, UserRoundCheck } from "lucide-react";
import { id } from "./api";
import { Brand, Notice } from "./ui";
import { useOffsetList } from "./useOffsetList";

export function BindingRecovery({ call, back }) {
  const path = "/me/previous-bindings";
  const [revision, setRevision] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const list = useOffsetList(call, path, revision);

  async function confirm(binding) {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await call(path + "/" + id(binding.orgId) + "/" + id(binding.memberId), { method: "POST" });
      setMessage(`已确认「${binding.organizationName}」的人员绑定，请联系该机构的根管理员恢复人员资格。`);
      setRevision((value) => value + 1);
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="platform-page">
      <header className="platform-header"><Brand />
        <button className="secondary" type="button" onClick={back}><ArrowLeft size={17} /> 返回平台</button>
      </header>
      <main className="platform-main platform-picker">
        <header className="platform-title"><UserRoundCheck size={25} /><h1>恢复人员绑定</h1></header>
        <Notice error>{error || list.error}</Notice>
        <Notice>{message}</Notice>
        {list.loading && <p role="status">正在读取可恢复绑定…</p>}
        {list.error && <button className="secondary" onClick={list.retry}>重试</button>}
        {!list.loading && !list.error && !list.items.length && !message && <Notice>当前账号暂无可恢复的绑定。</Notice>}
        {list.items.map((binding) => <article key={binding.orgId + ":" + binding.memberId} className="platform-card">
          <h2>{binding.organizationName}</h2>
          <p>{binding.memberName}</p>
          <button className="primary" type="button" disabled={busy} onClick={() => confirm(binding)}>确认恢复绑定</button>
        </article>)}
        <div className="platform-actions">
          {list.previous && <button className="secondary" disabled={busy || list.loading} onClick={list.previous}>上一页</button>}
          {list.next && <button className="secondary" disabled={busy || list.loading} onClick={list.next}>下一页</button>}
        </div>
      </main>
    </div>
  );
}
