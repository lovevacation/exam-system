/** 展示个人作答记录、成绩和可用反馈。 */
import React, { useEffect, useState } from "react";
import { id } from "../api";
import { displayTime } from "../exam-organizer/model";
import { Dialog, Notice } from "../ui";
import { useResource } from "../useResource";
import { hasWrongScore, MarkWrongButton } from "./MarkWrongButton";
import { ActiveSession } from "./ActiveSession";
import { LearningFeedback, SessionReview } from "./LearningFeedback";
import { learningModes, learningStatus, scoreValid } from "./model";

const methods = { AUTO: "自动评分", SELF: "本人自评", PENDING: "待自评", UNAVAILABLE: "来源不可用" };
const markKey = (mark) => JSON.stringify([mark.position, mark.leaf]);

function SelfScore({ call, route, record, close, saved }) {
  const marks = record.marks.filter((mark) => mark.method === "PENDING");
  const [values, setValues] = useState({});
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const selected = marks.filter((mark) => values[markKey(mark)]?.trim());

  async function submit(event) {
    event.preventDefault();
    setError("");
    if (selected.some((mark) => !scoreValid(values[markKey(mark)], mark.maxScore))) {
      setError("自评分须在 0 至该项满分之间，最多两位小数。");
      return;
    }
    setBusy(true);
    try {
      saved(await call(route + "/self-scores", { method: "PATCH", body: {
        revision: record.revision,
        scores: selected.map((mark) => ({ position: mark.position, leaf: mark.leaf, earnedScore: values[markKey(mark)] })),
      } }));
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  return <Dialog title="主观题自评" close={() => {
    if (!busy && (!selected.length || window.confirm("确定放弃未保存的自评？"))) close();
  }}>
    <form className="dialog-content question-fields" onSubmit={submit}>
      <Notice error>{error}</Notice>
      {marks.map((mark) => <label key={markKey(mark)}>
        第 {mark.position} 题 · {mark.leaf} · 满分 {mark.maxScore}
        <input type="text" inputMode="decimal" disabled={busy} value={values[markKey(mark)] || ""}
          onChange={(event) => setValues({ ...values, [markKey(mark)]: event.target.value })} />
      </label>)}
      <button className="primary" disabled={busy || !selected.length}>保存自评</button>
    </form>
  </Dialog>;
}

function RecordDetails({ record, call, org, route, sessionPath, updateRecord, reload, back, backLabel }) {
  const [open, setOpen] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const canReview = record.state === "SUBMITTED" && record.detailsAvailable;
  const canFeedback = canReview && record.feedbackAvailable;
  const canSelf = canFeedback && record.marks.some((mark) => mark.method === "PENDING");

  async function remove() {
    if (!window.confirm("确定删除本条个人学习记录？")) return;
    setBusy(true);
    setError("");
    try {
      await call(route, { method: "DELETE" });
      back("学习记录已删除。");
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  const marksByPosition = new Map();
  for (const mark of record.marks) {
    if (!marksByPosition.has(mark.position)) marksByPosition.set(mark.position, []);
    marksByPosition.get(mark.position).push(mark);
  }

  return <section className="platform-card question-fields">
    <div className="question-section-heading">
      <h2>{learningModes[record.mode]}记录</h2>
      <button type="button" className="secondary" disabled={busy} onClick={() => back()}>{backLabel}</button>
    </div>
    <Notice error>{error}</Notice>
    <p><strong>{learningStatus(record)}</strong> · {record.sources.length} 题 · 开始于 {displayTime(record.startedAt)}</p>
    {record.total != null ? <p>总分 {record.total} / {record.maximum}</p> :
      record.maximum != null && <p>已评 {record.partial} / {record.maximum} 分</p>}
    {record.finishedAt && <small>提交于 {displayTime(record.finishedAt)} · 成绩有效至 {displayTime(record.scoreEnd)}</small>}
    {record.autoSubmitted && <Notice>已到截止时间，系统提交了最后一次保存的作答。</Notice>}
    {canReview && !canFeedback && record.feedbackAt &&
      <p>参考反馈开放于 {displayTime(record.feedbackAt)}。</p>}
    {canReview ? <small>作答详情有效至 {displayTime(record.sessionEnd)}</small>
      : record.finishedAt && <small>作答详情与反馈已到期或会话已中断。</small>}
    <div className="platform-actions">
      {canReview && <button type="button" className="secondary" onClick={() => setOpen({ kind: "review" })}>查看本次作答</button>}
      {canSelf && <button type="button" className="primary" onClick={() => setOpen({ kind: "self" })}>主观题自评</button>}
      <button type="button" className="secondary" disabled={busy} onClick={reload}>刷新记录</button>
      <button type="button" className="text-button" disabled={busy} onClick={remove}>删除学习记录</button>
    </div>
    <ul className="space-records">{record.sources.map((source) => <li key={source.position}>
      <div><strong>第 {source.position} 题</strong>
        {(marksByPosition.get(source.position) || []).map((mark) => <small key={mark.leaf}>
          {mark.leaf} · {mark.earnedScore != null ? `${mark.earnedScore} / ${mark.maxScore}` : `满分 ${mark.maxScore}`}
          {" · "}{methods[mark.method] || mark.method}
        </small>)}</div>
      <div className="platform-actions">
        <button type="button" className="secondary" onClick={() => setOpen({ kind: "source", source })}>查看来源</button>
        {canFeedback && <button type="button" className="secondary" onClick={() => setOpen({ kind: "feedback", source })}>查看反馈</button>}
        {hasWrongScore(marksByPosition.get(source.position)) && <MarkWrongButton call={call} org={org.id}
          source="LEARNING" activityId={record.id} position={source.position} />}
      </div>
    </li>)}</ul>
    {open?.kind === "self" && <SelfScore {...{ call, route, record }} close={() => setOpen(null)} saved={(updated) => {
      setOpen(null);
      updateRecord(updated);
    }} />}
    {open?.kind === "review" && <SessionReview {...{ call, org }} path={sessionPath} close={() => setOpen(null)} />}
    {open?.source && <LearningFeedback {...{ call, org, route }} source={open.source} feedback={open.kind === "feedback"} close={() => setOpen(null)} />}
  </section>;
}

function ResumeSession({ call, path, initial, updateRecord, reload, back, backLabel, ...props }) {
  const resource = useResource(call, initial ? null : path);
  const session = initial || resource.data;
  useEffect(() => {
    if (session && session.record.state !== "ACTIVE") updateRecord(session.record);
  }, [session, updateRecord]);

  if (session?.record.state === "ACTIVE") return <ActiveSession {...{ call, path, session, updateRecord, reload, back, backLabel }} {...props} />;
  return <section className="platform-card question-fields">
    <Notice error>{resource.error}</Notice>
    {resource.loading && <p role="status">正在读取作答…</p>}
    <button type="button" className="secondary" onClick={reload}>重新读取学习记录</button>
    <button type="button" className="secondary" onClick={() => back()}>{backLabel}</button>
  </section>;
}

export function LearningRecord({ base, org, call, recordId, initial, reportUnsaved, back, backLabel = "返回学习记录" }) {
  const route = base + "/records/" + id(recordId);
  const sessionPath = base + "/sessions/" + id(recordId);
  const [seed, setSeed] = useState(initial);
  const [updated, setUpdated] = useState(initial?.record || null);
  const resource = useResource(call, route);
  const record = updated || resource.data;
  function reload() {
    setSeed(null);
    setUpdated(null);
    resource.retry();
  }

  if (record?.state === "ACTIVE") return <ResumeSession path={sessionPath} initial={seed}
    {...{ org, call, reportUnsaved, back, reload, backLabel }} updateRecord={setUpdated} />;
  if (record) return <RecordDetails {...{ record, call, org, route, sessionPath, back, reload, backLabel }} updateRecord={setUpdated} />;
  return <section className="platform-card question-fields">
    <Notice error>{resource.error}</Notice>
    {resource.loading && <p role="status">正在读取学习记录…</p>}
    <button type="button" className="secondary" onClick={() => back()}>{backLabel}</button>
  </section>;
}
