/** 管理机构场次列表和场次编辑上下文。 */
import React, { useState } from "react";
import { CalendarCheck, Plus } from "lucide-react";
import { id, query } from "../api";
import { Notice, PageControls } from "../ui";
import { useIdempotentPost } from "../useIdempotentPost";
import { ExamEditor, ReasonDialog } from "./ExamEditor";
import { displayTime, states } from "./model";
import { ExamGrading } from "../grading/ExamGrading";
import { useCursorPage } from "../useCursorPage";

function ExamList({ title, path, call, busy, action, select }) {
  const page = useCursorPage(call, path);
  return <section className="platform-card">
    <h2>{title}</h2>
    {!page.busy && !page.error && page.rows.length === 0 && <p>暂无考试。</p>}
    <ul className="space-records">
      {page.rows.map((exam) => <li key={exam.id}>
        <div><strong>{exam.title}</strong><small>{states[exam.state]} · {displayTime(exam.startAt)}</small></div>
        <button className="secondary" type="button" disabled={busy} onClick={() => select(exam)}>{action}</button>
      </li>)}
    </ul>
    <PageControls page={page} label={title} />
  </section>;
}

export function ExamWorkspace({ org, call, examContexts, reportUnsaved }) {
  const [contextId, setContextId] = useState("");
  const [editor, setEditor] = useState(null);
  const [showArchives, setShowArchives] = useState(false);
  const [archivedExam, setArchivedExam] = useState(null);
  const [target, setTarget] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const create = useIdempotentPost(call);
  const organization = "/organizations/" + id(org.id);
  const base = organization + "/exams";
  const context = examContexts.find((item) => item.id === contextId) || examContexts[0];

  async function run(action) {
    setError("");
    setMessage("");
    setBusy(true);
    try {
      await action();
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  return <div className="content management-content">
    <header className="page-heading">
      <div><h1><CalendarCheck size={25} /> 考试管理</h1><p>{org.name}</p></div>
    </header>
    <Notice error>{!target && error}</Notice>
    <Notice>{message}</Notice>
    {!context ? <p>当前账号没有可发布考试的单位。</p> : archivedExam ?
      <ExamGrading exam={archivedExam} base={organization} call={call} archived back={() => setArchivedExam(null)} />
      : editor ? <ExamEditor
      key={editor.exam?.id || "new"} organization={organization} context={editor.context} initial={editor.exam}
      {...{ base, call, create, reportUnsaved }} close={(notice) => {
        setEditor(null);
        setMessage(notice || "");
      }} /> : <>
      <section className="platform-card exam-context">
        <label>发布单位<select value={context.id} disabled={busy} onChange={(event) => {
          setContextId(event.target.value);
          setError("");
          setMessage("");
        }}>
          {examContexts.map((item) => <option key={item.id} value={item.id}>{item.path.join(" › ")}</option>)}
        </select></label>
        <button type="button" className="primary" disabled={busy} onClick={() => {
          setError("");
          setMessage("");
          setEditor({ context, exam: null });
        }}><Plus size={17} /> 新建考试</button>
      </section>
      <div className="platform-actions">
        <button type="button" className="secondary" disabled={busy} aria-pressed={showArchives} onClick={() => {
          setShowArchives(!showArchives);
          setError("");
          setMessage("");
        }}>{showArchives ? "显示未归档考试" : "显示已归档考试"}</button>
      </div>
      {showArchives ? <ExamList key={context.id} title="我负责的已归档考试" path={base + query({ contextId: context.id, archived: true })}
        {...{ call, busy }} action="归档后纠错" select={setArchivedExam} /> : <div className="management-forms" key={context.id}>
        <ExamList title="我的考试活动" path={base + query({ contextId: context.id })} {...{ call, busy }} action="打开考试"
          select={(row) => run(async () => setEditor({ context, exam: await call(base + "/" + id(row.id)) }))} />
        <ExamList title="可接管考试" path={base + "/contexts/" + id(context.id) + "/takeovers"} {...{ call, busy }} action="接管考试"
          select={(row) => { setError(""); setMessage(""); setTarget(row); }} />
      </div>}
      {target && <ReasonDialog action="接管考试" title={target.title} {...{ busy, error }} close={() => {
        setTarget(null);
        setError("");
      }} confirm={(reason) => run(async () => {
        const exam = await call(base + "/" + id(target.id) + "/takeover", {
          method: "POST", body: { reason, revision: target.revision },
        });
        setEditor({ context, exam });
        setTarget(null);
        setMessage("已接管考试。");
      })} />}
    </>}
  </div>;
}
