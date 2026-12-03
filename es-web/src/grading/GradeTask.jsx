/** 编辑单个阅卷任务，并提交带修订号的评分结果。 */
import React, { useEffect, useState } from "react";
import { downloadFile, Notice } from "../ui";
import { useResource } from "../useResource";
import { itemAttachment, kinds, ResultHeading, scoreMarkLabel, WorkQuestions } from "./ResultView";

const keyFor = (item) => JSON.stringify([item.position, item.leafKey]);

function TaskSheet({ initial, call, path, reportUnsaved, complete, reload, close }) {
  const [work, setWork] = useState(initial);
  const [edits, setEdits] = useState({});
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [needsReload, setNeedsReload] = useState(false);
  const [receiptRequest, setReceiptRequest] = useState(null);
  const correction = work.task.kind === "CORRECTION";
  const dirty = Boolean(Object.keys(edits).length || reason.trim());
  useEffect(() => {
    reportUnsaved(dirty || busy || Boolean(receiptRequest));
    return () => reportUnsaved(false);
  }, [busy, dirty, receiptRequest, reportUnsaved]);

  function leave(action) {
    if ((!dirty && !receiptRequest) || window.confirm("离开会丢弃本地评分修改。确定继续？")) action();
  }

  function values(item) {
    return edits[keyFor(item)] || { earnedScore: item.earnedScore == null ? "" : String(item.earnedScore), comment: item.comment || "" };
  }

  function change(item, field, value) {
    const key = keyFor(item);
    const next = { ...values(item), [field]: value };
    setEdits((current) => {
      const updated = { ...current, [key]: next };
      if (next.earnedScore === String(item.earnedScore ?? "") && next.comment === (item.comment || "")) delete updated[key];
      return updated;
    });
  }

  async function submit(final) {
    setError("");
    setNotice("");
    let payload = receiptRequest;
    if (!payload) {
      const scores = [];
      let needsReason = correction;
      for (const item of work.result.items) {
        const value = edits[keyFor(item)];
        if (!value) continue;
        if (!/^\d+(\.\d{1,2})?$/.test(value.earnedScore) || Number(value.earnedScore) > item.maxScore) {
          setError(`${item.position} · ${item.leafKey} 的得分须在 0 至 ${item.maxScore} 之间，最多两位小数。`);
          return;
        }
        if (item.earnedScore != null) needsReason = true;
        scores.push({ position: item.position, leafKey: item.leafKey, ...value });
      }
      if (needsReason && !reason.trim()) {
        setError("请填写改分或纠错理由。");
        return;
      }
      if (final && work.result.items.some((item) => item.earnedScore == null && !edits[keyFor(item)])) {
        setError("仍有未评分项，请完成评分后提交。");
        return;
      }
      if (!final && !scores.length) return;
      if (final && !window.confirm(correction ? "确认提交更正并完成本次纠错？" : "确认完成阅卷并定稿？")) return;
      payload = { assignmentRevision: work.task.assignmentRevision, resultRevision: work.result.revision, scores, reason: reason.trim() };
    }
    setBusy(true);
    try {
      if (final) {
        const receipt = await call(path + "/complete", { method: "POST", body: payload });
        complete(receipt);
      } else {
        const result = await call(path + "/scores", { method: "PUT", body: payload });
        setWork((current) => ({ ...current, result }));
        setEdits({});
        setReason("");
        setNotice("评分已保存。");
      }
    } catch (failure) {
      setError(failure.message);
      if (final) setReceiptRequest(!failure.status || failure.status >= 500 ? payload : null);
      if ([403, 404, 409].includes(failure.status)) setNeedsReload(true);
    } finally {
      setBusy(false);
    }
  }

  const locked = busy || needsReload || Boolean(receiptRequest);
  return <section className="platform-card question-fields">
    <div className="question-section-heading">
      <h2>{work.result.examTitle} · {kinds[work.task.kind]}</h2>
      <button className="secondary" type="button" disabled={busy} onClick={() => leave(close)}>返回阅卷工作台</button>
    </div>
    <Notice error>{error}</Notice><Notice>{notice}</Notice>
    <ResultHeading result={work.result} />
    {work.assignmentReason && <p>分派理由 · {work.assignmentReason}</p>}
    {work.result.items.some((item) => item.mark === "AUTO") &&
      <p>如需修改自动评分，请展开相应题目，填写新得分和理由。</p>}
    {needsReload && <button type="button" className="secondary" onClick={() => leave(reload)}>重新读取任务</button>}
    <WorkQuestions work={work} attachment={(position, file, answer) =>
      downloadFile(call, itemAttachment(path, position, file, answer)).catch((failure) => setError(failure.message))}
      scoreFields={(items, number) => <div className="grading-criteria">
        {items.map((item) => <div key={keyFor(item)} className="question-line">
          <label>第 {number} 题 · {item.leafKey} 得分（满分 {item.maxScore}）
            <input type="text" inputMode="decimal" value={values(item).earnedScore} disabled={locked}
              onChange={(event) => change(item, "earnedScore", event.target.value)} />
            {item.earnedScore != null && <small className="grading-original-score">
              原{scoreMarkLabel(item.mark)} · {item.earnedScore} / {item.maxScore} 分
            </small>}
          </label>
          <label>评语<input maxLength={2000} value={values(item).comment} disabled={locked}
            onChange={(event) => change(item, "comment", event.target.value)} /></label>
        </div>)}
      </div>} />
    <label>{correction ? "纠错理由" : "改分理由"}<textarea maxLength={2000} disabled={locked} value={reason}
      onChange={(event) => setReason(event.target.value)} /></label>
    <div className="platform-actions">
      {!correction && <button type="button" className="secondary" disabled={locked || !Object.keys(edits).length} onClick={() => submit(false)}>保存评分</button>}
      <button type="button" className="primary" disabled={busy || needsReload} onClick={() => submit(true)}>
        {receiptRequest ? "重试获取完成回执" : correction ? "完成纠错" : "完成阅卷"}
      </button>
    </div>
  </section>;
}

export function GradeTask({ call, path, reportUnsaved, close, complete }) {
  const resource = useResource(call, path);
  if (resource.data) return <TaskSheet initial={resource.data} reload={resource.retry} {...{ call, path, reportUnsaved, close, complete }} />;
  return <section className="platform-card">
    <Notice error>{resource.error}</Notice>
    {resource.loading && <p role="status">正在读取阅卷任务…</p>}
    <button type="button" className="secondary" onClick={close}>返回阅卷工作台</button>
  </section>;
}
