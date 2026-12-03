/** 浏览冻结快照及其版本详情。 */
import React, { useEffect, useState } from "react";
import { id, instant, query } from "../api";
import { types } from "../data";
import { ContentFields } from "../questions/ContentFields";
import { answerFiles, forSave } from "../questions/content";
import { downloadFile, Notice, QuestionBody } from "../ui";
import { paperPositions } from "./model";
import { PaperQuestion } from "./PaperQuestion";

const PAGE_SIZE = 20;

function SnapshotBuilder({ paper, path, call, run, busy, notice, changed, cancel, finished }) {
  const [draft, setDraft] = useState(null);
  const [position, setPosition] = useState("");
  const [edits, setEdits] = useState({});
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const positions = new Map(paperPositions(paper.structure).map((item) => [item.key, item]));

  useEffect(() => {
    const controller = new AbortController();
    call(path + "/snapshot-draft", { signal: controller.signal })
      .then((data) => { if (!controller.signal.aborted) setDraft(data); })
      .catch((failure) => { if (!controller.signal.aborted) setError(failure.message); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [call, path]);

  const items = draft?.snapshot.items || [];
  const current = items.find((item) => item.position === position) || items[0];
  const complete = items.length === positions.size && items.length > 0;
  const currentAnswer = current && (edits[current.position] || current.content);

  async function save() {
    const submitted = items.map((item) => edits[item.position]
      ? { ...item, content: forSave(edits[item.position]) }
      : item);
    const ok = await run(async () => {
      await call(path + "/snapshots", {
        method: "POST",
        body: { revision: draft.revision, snapshot: { ...draft.snapshot, items: submitted } },
      });
      return call(path);
    }, "整卷快照已保存。");
    if (ok) finished();
  }

  function download(file, answer = false) {
    const endpoint = path + "/items/" + id(current.position) + "/attachments/" + id(file)
      + (answer ? "?answer=true" : "");
    downloadFile(call, endpoint).catch((failure) => setError(failure.message));
  }

  return (
    <section className="platform-card paper-layout">
      <div className="question-section-heading">
        <div><h2>整卷内容</h2><p>可以调整本卷的题面、答案与解析。保存的快照可用于发布考试。</p></div>
        <button className="secondary" type="button" disabled={busy} onClick={cancel}>返回快照列表</button>
      </div>
      <Notice error>{error}</Notice>
      {loading && <p role="status">正在读取编辑题项…</p>}
      {draft && <>
        <p>已填 {items.length} / {positions.size} 题 · {paper.maxScore} 分</p>
        {current && <>
          <label>编辑题位<select value={current.position} disabled={busy} onChange={(event) => setPosition(event.target.value)}>
            {items.map((item) => <option key={item.position} value={item.position}>
              第 {positions.get(item.position)?.number} 题 · {(edits[item.position] || item.content).title}
            </option>)}
          </select></label>
          <fieldset className="question-form-reset" disabled={busy}>
            <ContentFields key={current.position} content={currentAnswer} change={(content) => {
              setEdits((values) => ({ ...values, [current.position]: content }));
              changed(true);
            }} />
          </fieldset>
          <details className="paper-sources"><summary>选题附件</summary>
            <QuestionBody content={current.content} attachment={download} />
            {Array.from(new Set(answerFiles(current.content))).map((file, index) => <button key={file}
              type="button" className="text-button" onClick={() => download(file, true)}>下载答案附件 {index + 1}</button>)}
          </details>
        </>}
        {!complete && <Notice>请先填满题位。</Notice>}
        {notice}
        <button className="primary" type="button" disabled={busy || !complete} onClick={save}>保存整卷快照</button>
      </>}
    </section>
  );
}

function SnapshotHistory({ paper, path, call }) {
  const [history, setHistory] = useState([]);
  const [cursors, setCursors] = useState([0]);
  const [selected, setSelected] = useState("");
  const [snapshot, setSnapshot] = useState(null);
  const [modal, setModal] = useState(null);
  const [historyError, setHistoryError] = useState("");
  const [error, setError] = useState("");
  const cursor = cursors.at(-1);
  const current = selected || paper.latestSnapshotId;

  useEffect(() => {
    const controller = new AbortController();
    setHistory([]);
    setHistoryError("");
    call(path + "/snapshots" + query({ after: cursor, limit: PAGE_SIZE }), { signal: controller.signal })
      .then((items) => { if (!controller.signal.aborted) setHistory(items); })
      .catch((failure) => { if (!controller.signal.aborted) setHistoryError(failure.message); });
    return () => controller.abort();
  }, [call, cursor, paper.latestSnapshotId, path]);

  useEffect(() => {
    if (!current) return;
    const controller = new AbortController();
    setSnapshot(null);
    setError("");
    call(path + "/snapshots/" + id(current), { signal: controller.signal })
      .then((data) => { if (!controller.signal.aborted) setSnapshot(data); })
      .catch((failure) => { if (!controller.signal.aborted) setError(failure.message); });
    return () => controller.abort();
  }, [call, current, path]);

  return (
    <section className="platform-card paper-layout">
      <h2>历史快照</h2>
      <Notice error>{historyError}</Notice>
      <Notice error>{error}</Notice>
      {!current && !historyError && <p>暂无已保存快照。</p>}
      {current && <>
        <label>选择快照<select value={current} onChange={(event) => setSelected(event.target.value)}>
          {!history.some((entry) => entry.id === current) && <option value={current}>
            {current === paper.latestSnapshotId ? "最近保存的快照" : "已选快照"}
          </option>}
          {history.map((entry) => <option key={entry.id} value={entry.id}>快照 {entry.snapshotNo} · {entry.title}</option>)}
        </select></label>
        {(cursors.length > 1 || history.length === PAGE_SIZE) && <div className="platform-actions">
          <button className="secondary" type="button" disabled={cursors.length <= 1} onClick={() => setCursors((entries) => entries.slice(0, -1))}>上一页快照</button>
          <button className="secondary" type="button" disabled={history.length !== PAGE_SIZE} onClick={() =>
            setCursors((entries) => [...entries, history.at(-1).snapshotNo])}>下一页快照</button>
        </div>}
      </>}
      {current && !snapshot && !error && <p role="status">正在读取快照…</p>}
      {snapshot && <>
        <p>快照 {snapshot.snapshotNo} · {snapshot.maxScore} 分 · {new Date(instant(snapshot.createdAt)).toLocaleString("zh-CN")}</p>
        <ol className="space-records paper-position-list">
          {snapshot.body.items.map((item, index) => <li key={item.position}>
            <div><strong>第 {index + 1} 题 · {item.content.title}</strong>
              <small>{types[item.content.type]}{item.locallyEdited && " · 本卷调整"}</small></div>
            <div className="platform-actions">
              <button className="text-button" type="button" onClick={() => setModal({ item, source: false })}>查看快照题项</button>
              <button className="text-button" type="button" onClick={() => setModal({ item, source: true })}>查看快照原题</button>
            </div>
          </li>)}
        </ol>
      </>}
      {modal && <PaperQuestion title={modal.source ? "原题版本" : "快照题项"} content={modal.source ? undefined : modal.item.content}
        endpoint={path + "/snapshots/" + id(snapshot.id) + "/items/" + id(modal.item.position)}
        source={modal.source} call={call} close={() => setModal(null)} />}
    </section>
  );
}

export function PaperSnapshots({ paper, path, call, run, busy, dirty, changed, canBuild, notice }) {
  const [building, setBuilding] = useState(false);
  if (building && paper.state === "DRAFT") return <SnapshotBuilder {...{ paper, path, call, run, busy, changed, notice }}
    cancel={() => {
      if (dirty && !window.confirm("放弃尚未保存的整卷修改？")) return;
      changed(false);
      setBuilding(false);
    }} finished={() => { changed(false); setBuilding(false); }} />;

  return (
    <>
      {paper.state === "DRAFT" && <section className="platform-card">
        <h2>保存新快照</h2>
        {!canBuild && <p>请先填满题位，并替换不可用的来源。</p>}
        <button className="primary" type="button" disabled={busy || !canBuild} onClick={() => setBuilding(true)}>编辑整卷内容</button>
      </section>}
      <SnapshotHistory key={paper.latestSnapshotId || "empty"} {...{ paper, path, call }} />
    </>
  );
}
