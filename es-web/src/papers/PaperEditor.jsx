/** 组合组卷结构、题目维护及版本提交。 */
import React, { useEffect, useState } from "react";
import { ArrowLeft } from "lucide-react";
import { id, query } from "../api";
import { Notice } from "../ui";
import { PaperItems } from "./PaperItems";
import { PaperSnapshots } from "./PaperSnapshots";
import { PaperStructure } from "./PaperStructure";
import { PaperTransfer } from "./PaperTransfer";
import { paperPositions, paperStates } from "./model";

const tabs = [["structure", "结构与计分"], ["items", "选题与随机填充"], ["snapshots", "整卷快照"]];

export function PaperEditor({ initial, org, base, call, spaces, close, reportUnsaved }) {
  const path = base + "/papers/" + id(initial.id);
  const [paper, setPaper] = useState(initial);
  const [tab, setTab] = useState(initial.state === "COMPLETED" ? "snapshots" : "structure");
  const [dirty, setDirty] = useState(false);
  const [busy, setBusy] = useState(false);
  const [conflict, setConflict] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const [transferring, setTransferring] = useState(false);
  const [reloadCount, setReloadCount] = useState(0);
  const editable = paper.state === "DRAFT";
  const positions = paperPositions(paper.structure);
  const currentCount = Object.keys(paper.selections).length;
  const canBuild = currentCount > 0 && currentCount === positions.length
    && Number(paper.maxScore) > 0 && paper.items.every((item) => item.content);

  useEffect(() => {
    reportUnsaved(dirty || busy);
    return () => reportUnsaved(false);
  }, [busy, dirty, reportUnsaved]);

  function canLeave() {
    return !dirty || window.confirm("放弃尚未保存的试卷修改？");
  }

  async function run(action, notice, reconcile = setPaper) {
    setBusy(true);
    setError("");
    setMessage("");
    setConflict(false);
    try {
      const updated = await action();
      reconcile(updated);
      setDirty(false);
      setMessage(notice);
      return true;
    } catch (failure) {
      setError(failure.message);
      setConflict(failure.status === 409);
      return false;
    } finally {
      setBusy(false);
    }
  }

  function revise(action, notice) {
    return run(() => call(path + "/" + action, { method: "POST", body: { revision: paper.revision } }), notice);
  }

  function reload() {
    if (!canLeave()) return;
    run(() => call(path), "已读取当前试卷。", (updated) => {
      setPaper(updated);
      setReloadCount((value) => value + 1);
    });
  }

  return (
    <section className="paper-editor">
      <header className="platform-card">
        <div className="question-section-heading">
          <div><h2>{paper.title}</h2>
            <p>{paperStates[paper.state]} · 已填 {currentCount} / {positions.length} 题 · {paper.maxScore} 分
              {dirty && " · 有未保存修改"}</p>
          </div>
          <button className="secondary" type="button" disabled={busy} onClick={() => {
            if (canLeave()) close();
          }}><ArrowLeft size={17} /> 返回试卷列表</button>
        </div>
        <div className="platform-actions">
          {!editable && <button className="secondary" type="button" disabled={busy} onClick={() => revise("reopen", "试卷已重新打开，历史快照仍可使用。")}>
            重新打开编辑
          </button>}
          <button className="secondary" type="button" disabled={busy || dirty} onClick={() => {
            setError("");
            setTransferring(true);
          }}>转交试卷</button>
          {editable && <button className="text-button" type="button" disabled={busy} onClick={() => {
            if (window.confirm("作废这份试卷？已保存的历史快照仍按其保留规则处理。"))
              run(() => call(path + query({ revision: String(paper.revision) }), { method: "DELETE" }),
                "", () => close("试卷已作废。"));
          }}>作废试卷</button>}
        </div>
      </header>
      <nav className="management-tabs" aria-label="组卷步骤">
        {tabs.filter(([key]) => key !== "structure" || editable).map(([key, text]) => (
          <button key={key} className={tab === key ? "primary" : "secondary"} type="button" disabled={busy}
            aria-current={tab === key ? "page" : undefined} onClick={() => {
              if (tab !== key && canLeave()) {
                setDirty(false);
                setError("");
                setMessage("");
                setConflict(false);
                setTab(key);
              }
            }}>{text}</button>
        ))}
      </nav>
      <Notice error>{error}</Notice>
      <Notice>{message}</Notice>
      {conflict && <button className="secondary" type="button" disabled={busy} onClick={reload}>重新读取试卷</button>}
      {tab === "structure" && editable && <PaperStructure key={paper.revision + ":" + reloadCount} paper={paper} busy={busy}
        changed={setDirty} scope={{ base, call, spaces }} save={(input) => run(() => call(path + "/structure", {
          method: "PUT", body: { revision: paper.revision, ...input },
        }), "试卷结构已保存。")} />}
      {tab === "items" && <PaperItems key={reloadCount} {...{ org, call, path, paper, spaces, busy, error, run }}
        initialise={() => setError("")} />}
      {tab === "snapshots" && <PaperSnapshots key={reloadCount} {...{ paper, path, call, run, busy, dirty, canBuild }}
        changed={setDirty} notice={<Notice error>{error}</Notice>} />}
      {transferring && <PaperTransfer {...{ path, call, busy, error }} close={() => { if (!busy) setTransferring(false); }}
        transfer={(memberId) => run(() => call(path + "/transfer", { method: "POST", body: { revision: paper.revision, memberId } }),
          "", () => close("试卷已转交。"))} />}
    </section>
  );
}
