/** 编辑场次，预览并确认发布名单。 */
import React, { useEffect, useState } from "react";
import { id, query } from "../api";
import { Dialog, Notice, PageControls } from "../ui";
import { ExamConfig, ExamPaper } from "./ExamConfig";
import { configFields, displayTime, examConfig, participation, states } from "./model";
import { ExamGrading } from "../grading/ExamGrading";
import { useCursorPage } from "../useCursorPage";

export function ReasonDialog({ action, title, busy, error, close, confirm }) {
  const [reason, setReason] = useState("");
  return <Dialog title={action + " · " + title} close={() => { if (!busy) close(); }}>
    <form className="dialog-content question-fields" onSubmit={(event) => {
      event.preventDefault();
      if (reason.trim()) confirm(reason.trim());
    }}>
      <Notice error>{error}</Notice>
      <label>{action}原因<textarea required maxLength={2000} value={reason}
        onChange={(event) => setReason(event.target.value)} disabled={busy} /></label>
      <div className="platform-actions">
        <button type="button" className="secondary" disabled={busy} onClick={close}>返回</button>
        <button className="primary" disabled={busy || !reason.trim()}>确认{action}</button>
      </div>
    </form>
  </Dialog>;
}

function CandidatePreview({ preview }) {
  const [page, setPage] = useState(0);
  return <section className="question-subcard">
    <h3>候选名单预览（{preview.count} 人）</h3>
    {preview.count === 0 && <p>没有符合条件的考生。请调整候选身份后重新预览。</p>}
    <ul className="space-records">
      {preview.candidates.slice(page * 20, (page + 1) * 20).map((person) => <li key={person.memberId}>
        <strong>{person.name}</strong><small>匹配 {person.sources.length} 个身份</small>
      </li>)}
    </ul>
    {preview.count > 20 && <div className="platform-actions">
      <button type="button" className="secondary" disabled={!page} onClick={() => setPage(page - 1)}>上一页</button>
      <span>{page + 1} / {Math.ceil(preview.count / 20)}</span>
      <button type="button" className="secondary" disabled={(page + 1) * 20 >= preview.count} onClick={() => setPage(page + 1)}>下一页</button>
    </div>}
  </section>;
}

function FrozenRoster({ call, path }) {
  const page = useCursorPage(call, path + "/candidates");
  return <section className="question-subcard">
    <h3>冻结名单</h3>
    {page.rows.length === 0 && !page.busy && !page.error && <p>暂无考生。</p>}
    <ul className="space-records">{page.rows.map((person) => <li key={person.id}>
      <strong>{person.memberName}</strong>
      <small>{participation[person.participation] || person.participation} · 匹配 {person.sources.length} 个身份</small>
    </li>)}</ul>
    <PageControls page={page} label="考生" />
  </section>;
}

export function ExamEditor({ initial, context, base, organization, call, create, close, reportUnsaved }) {
  const [exam, setExam] = useState(initial);
  const [fields, setFields] = useState(() => configFields(initial));
  const [dirty, setDirty] = useState(false);
  const [preview, setPreview] = useState(null);
  const [dialog, setDialog] = useState(null);
  const [grading, setGrading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [conflict, setConflict] = useState(false);
  const [message, setMessage] = useState("");
  const path = exam && base + "/" + id(exam.id);
  const draft = !exam || exam.state === "DRAFT";

  useEffect(() => {
    reportUnsaved(dirty || busy);
    return () => reportUnsaved(false);
  }, [dirty, busy, reportUnsaved]);

  function change(field, value) {
    setFields((current) => ({ ...current, [field]: value }));
    setDirty(true);
    setPreview(null);
  }

  async function run(action, onError) {
    setBusy(true);
    setError("");
    setMessage("");
    setConflict(false);
    try {
      await action();
    } catch (failure) {
      setError(failure.message);
      setConflict(Boolean(exam && failure.status === 409));
      onError?.(failure);
    } finally {
      setBusy(false);
    }
  }

  function save(event) {
    event.preventDefault();
    run(async () => {
      const config = examConfig(fields, exam);
      const saved = exam
        ? await call(path, { method: "PUT", body: { config, revision: exam.revision } })
        : await create(base, { contextId: context.id, config });
      setExam(saved);
      setFields(configFields(saved));
      setDirty(false);
      setPreview(null);
      setMessage("草稿已保存。");
    });
  }

  function verifyCandidates() {
    setPreview(null);
    run(async () => {
      setPreview(await call(path + "/candidate-preview", { method: "POST", body: { revision: exam.revision } }));
    });
  }

  function publish() {
    if (!window.confirm("发布后将冻结时间、整卷快照和考生名单。确定发布？")) return;
    run(async () => {
      setExam(await call(path + "/publish", {
        method: "POST", body: { revision: preview.revision, expectedRosterDigest: preview.digest },
      }));
      setPreview(null);
      setMessage("考试已发布。");
    }, (failure) => {
      if (failure.status === 409) setPreview(null);
    });
  }

  function reload() {
    if (dirty && !window.confirm("确定丢弃本地改动并重新读取考试？")) return;
    run(async () => {
      const latest = await call(path);
      setExam(latest);
      setFields(configFields(latest));
      setDirty(false);
      setPreview(null);
      setDialog(null);
    });
  }

  function discard() {
    if (!window.confirm("确定删除此考试草稿？")) return;
    run(async () => {
      await call(path + query({ revision: String(exam.revision) }), { method: "DELETE" });
      close("考试草稿已删除。");
    });
  }

  const stateAction = dialog === "invalidate" || dialog === "cancel";

  function changeExamState(reason) {
    const invalidating = dialog === "invalidate";
    run(async () => {
      setExam(await call(path + "/" + dialog, { method: "POST", body: { revision: exam.revision, reason } }));
      setDialog(null);
      setMessage(invalidating ? "考试已标记为无效。" : "考试已取消。");
    });
  }

  if (grading) return <ExamGrading exam={exam} base={organization} call={call}
    back={() => setGrading(false)} onArchive={close} />;

  return <section className="platform-card question-fields">
    <div className="question-section-heading">
      <div><h2>{exam?.title || "新建考试"}</h2><small>发布单位 · {context.path.join(" › ")}</small></div>
      <button type="button" className="secondary" disabled={busy} onClick={() => {
        if (!dirty || window.confirm("当前编辑尚未保存。确定离开？")) close();
      }}>返回考试列表</button>
    </div>
    <Notice error>{!stateAction && error}</Notice>
    <Notice>{message}</Notice>
    {conflict && !dialog && <button type="button" className="secondary" disabled={busy} onClick={reload}>重新读取考试</button>}
    {draft ? <>
      <form className="question-fields" onSubmit={save}>
        <ExamConfig {...{ fields, change, call, busy }} contextPath={base + "/contexts/" + id(context.id)} />
        <div className="platform-actions">
          <button className="primary" disabled={busy || Boolean(exam && !dirty)}>{exam ? "保存草稿" : "创建草稿"}</button>
          {exam && <>
            <button type="button" className="secondary" disabled={busy || dirty} onClick={verifyCandidates}>预览候选名单</button>
            <button type="button" className="secondary" disabled={busy} onClick={discard}>删除草稿</button>
          </>}
        </div>
      </form>
      {dirty && exam && <small>保存变更后可预览名单。</small>}
      {preview && <>
        <CandidatePreview preview={preview} />
        <button type="button" className="primary" disabled={busy || preview.count === 0} onClick={publish}>发布考试</button>
      </>}
    </> : <>
      <p>{states[exam.phase] || states[exam.state]} · {exam.candidateCount} 名考生 · {exam.durationMinutes} 分钟</p>
      <p>{displayTime(exam.startAt)} 至 {displayTime(exam.endAt)}</p>
      {exam.cancellationReason && <p>取消原因 · {exam.cancellationReason}</p>}
      {exam.invalidationReason && <p>标记无效的原因 · {exam.invalidationReason}</p>}
      <div className="platform-actions">
        <button type="button" className="secondary" onClick={() => setDialog("paper")}>查看绑定试卷</button>
        {exam.state === "PUBLISHED" && <button type="button" className="secondary" onClick={() => setGrading(true)}>阅卷与成绩</button>}
        {exam.state === "INVALIDATED" && <button type="button" className="secondary" onClick={() => setGrading(true)}>查看历史成绩</button>}
        {exam.phase === "UPCOMING" && <button type="button" className="secondary" onClick={() => {
          setError("");
          setDialog("cancel");
        }}>取消考试</button>}
        {exam.phase === "ENDED" && <button type="button" className="secondary" onClick={() => {
          setError("");
          setDialog("invalidate");
        }}>标记考试无效</button>}
      </div>
      <FrozenRoster key={exam.revision} {...{ call, path }} />
      {dialog === "paper" && <ExamPaper title="绑定试卷" path={path + "/paper"} call={call} bound close={() => setDialog(null)} />}
      {stateAction && <ReasonDialog action={dialog === "invalidate" ? "标记考试无效" : "取消考试"}
        title={exam.title} {...{ busy, error }} confirm={changeExamState} close={() => {
        setDialog(null);
        setError("");
      }} />}
    </>}
  </section>;
}
