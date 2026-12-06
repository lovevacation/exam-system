/** 管理当前自测的作答、提交和截止状态。 */
import React, { useEffect, useState } from "react";
import { id, instant } from "../api";
import { displayTime } from "../exam-organizer/model";
import { downloadFile, Notice, QuestionBody, questionPath } from "../ui";
import { learningModes } from "./model";

export function ActiveSession({ org, call, path, session, reportUnsaved, updateRecord, reload, back, backLabel }) {
  const [answers, setAnswers] = useState(session.answers);
  const [dirty, setDirty] = useState({});
  const [revision, setRevision] = useState(session.record.revision);
  const [position, setPosition] = useState(0);
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState("");
  const [error, setError] = useState("");
  const [conflict, setConflict] = useState(false);
  const [pendingSubmit, setPendingSubmit] = useState(null);
  const [remaining, setRemaining] = useState(() => session.record.answerDeadline
    ? Math.max(0, Math.ceil((instant(session.record.answerDeadline) - instant(session.serverNow)) / 1000)) : null);
  const expired = remaining === 0;
  const unsaved = Object.keys(dirty).length > 0;
  const sources = session.record.sources;
  const source = sources[position];
  const item = session.questions[source.position];

  useEffect(() => {
    if (!session.record.answerDeadline) return;
    const cutoff = Date.now() + instant(session.record.answerDeadline) - instant(session.serverNow);
    const timer = setInterval(() => {
      const seconds = Math.max(0, Math.ceil((cutoff - Date.now()) / 1000));
      setRemaining(seconds);
      if (!seconds) {
        clearInterval(timer);
        reload();
      }
    }, 1000);
    return () => clearInterval(timer);
  }, [session, reload]);

  useEffect(() => {
    reportUnsaved(!expired && (unsaved || busy || pendingSubmit != null));
    return () => reportUnsaved(false);
  }, [reportUnsaved, unsaved, busy, pendingSubmit, expired]);

  function leave(action) {
    if ((!unsaved && pendingSubmit == null) || window.confirm("有尚未确认保存的答卷变更。确定离开？")) action();
  }

  function change(value) {
    setDirty((current) => ({ ...current, [source.position]: value }));
    setAnswers((current) => {
      const updated = { ...current };
      if (value == null) delete updated[source.position];
      else updated[source.position] = value;
      return updated;
    });
  }

  async function write(submit) {
    if (submit && pendingSubmit == null && !window.confirm("确定提交本次作答并查看反馈？")) return;
    setBusy(true);
    setError("");
    setNotice("");
    try {
      let current = pendingSubmit ?? revision;
      if (unsaved) {
        const saved = await call(path + "/answers", { method: "PATCH", body: { revision: current, answers: dirty } });
        current = saved.revision;
        setRevision(current);
        setDirty({});
      }
      if (submit) {
        setPendingSubmit(current);
        const result = await call(path + "/submit", { method: "POST", body: { revision: current } });
        updateRecord(result);
      } else {
        setNotice("作答已保存。");
      }
    } catch (failure) {
      setError(failure.message);
      if ([404, 409, 410].includes(failure.status)) setConflict(true);
    } finally {
      setBusy(false);
    }
  }

  function attachment(file) {
    downloadFile(call, questionPath(org.id, source) + "/versions/" + id(source.versionId) + "/attachments/" + id(file))
      .catch((failure) => setError(failure.message));
  }

  const editable = !expired && !busy && pendingSubmit == null && !conflict;
  return <section className="platform-card question-fields">
    <div className="question-section-heading">
      <div><h2>{learningModes[session.record.mode]}作答</h2><small>{remaining == null ? "作答及详情有效至 " + displayTime(session.record.sessionEnd)
        : "作答截止 " + displayTime(session.record.answerDeadline) + " · 剩余 " + Math.floor(remaining / 60)
          + " 分 " + (remaining % 60) + " 秒"}</small></div>
      <button type="button" disabled={busy} className="secondary" onClick={() => leave(back)}>{backLabel}</button>
    </div>
    <Notice error>{error}</Notice><Notice>{notice}</Notice>
    {conflict && <button type="button" className="secondary" onClick={() => leave(reload)}>重新读取学习记录</button>}
    <div className="answer-grid learning-positions" aria-label="选择题目">{sources.map((entry, index) =>
      <button type="button" key={entry.position} aria-pressed={index === position} aria-label={`第 ${index + 1} 题`}
        className={index === position ? "current" : answers[entry.position] ? "answered" : ""}
        onClick={() => setPosition(index)}>{index + 1}</button>)}</div>
    <section className="question-subcard">
      <h3>{position + 1}. {item.title}</h3>
      <QuestionBody key={source.position} content={item} answer={answers[source.position]} change={editable ? change : undefined} attachment={attachment} />
    </section>
    <div className="platform-actions">
      <button type="button" className="secondary" disabled={!editable || !unsaved} onClick={() => write(false)}>保存作答</button>
      <button type="button" className="primary" disabled={expired || busy || conflict} onClick={() => write(true)}>
        {pendingSubmit != null ? "重试确认提交" : "提交作答"}
      </button>
    </div>
  </section>;
}
