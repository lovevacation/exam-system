/** 汇总场次阅卷进度及负责人操作入口。 */
import React, { useState } from "react";
import { id } from "../api";
import { Dialog, downloadFile, Notice, PageControls } from "../ui";
import { useCursorPage } from "../useCursorPage";
import { useResource } from "../useResource";
import { displayTime } from "../exam-organizer/model";
import { AssignDialog } from "./AssignDialog";
import { ArchiveDialog, ResultPolicy } from "./GradingControls";
import { itemAttachment, ResultHeading, ResultScores, ScoreChanges, WorkQuestions } from "./ResultView";

function OwnerWork({ call, path, result, close }) {
  const resource = useResource(call, path + "/results/" + id(result.id) + "/work");
  const [error, setError] = useState("");
  return <Dialog title={result.candidateName + " · 答卷与参考"} close={close}>
    <div className="dialog-content question-fields">
      <Notice error>{resource.error || error}</Notice>
      {resource.loading && <p role="status">正在读取已交卷答卷…</p>}
      {resource.data && <WorkQuestions work={resource.data} attachment={(position, file, answer) =>
        downloadFile(call, itemAttachment(path + "/paper", position, file, answer)).catch((failure) => setError(failure.message))} />}
    </div>
  </Dialog>;
}

function ResultManagement({ call, base, path, contextId, archived, published, saved }) {
  const resultPath = path + (archived ? "/archived-results" : "/results");
  const page = useCursorPage(call, resultPath);
  const [dialog, setDialog] = useState(null);
  const [selected, setSelected] = useState([]);
  const [focused, setFocused] = useState(null);
  const canAssign = (row) => published && row.outcome === "NORMAL";
  const chosen = page.rows.filter((row) => selected.includes(row.id));
  const close = () => { setDialog(null); setFocused(null); };

  function toggle(row, checked) {
    setSelected((current) => checked ? [...current, row.id] : current.filter((key) => key !== row.id));
  }

  return <>
    <section className="question-subcard question-fields">
      <h3>{archived ? "归档成绩" : "本场成绩"}</h3>
      {!page.rows.length && !page.busy && !page.error && <p>暂无可查看的成绩。</p>}
      {published && <div className="platform-actions">
        <button type="button" className="primary" disabled={!chosen.length || page.busy}
          onClick={() => setDialog("batch")}>分派选中答卷（{chosen.length} / 100）</button>
        <button type="button" className="secondary" disabled={!chosen.length} onClick={() => setSelected([])}>清空选择</button>
      </div>}
      <ul className="space-records">{page.rows.map((row) => <li key={row.id}>
        <div>
          <ResultHeading result={row} />
          {canAssign(row) && <label className="exam-coordinate">
            <input type="checkbox" checked={selected.includes(row.id)} disabled={!selected.includes(row.id) && selected.length >= 100}
              onChange={(event) => toggle(row, event.target.checked)} />选择 {row.candidateName}
          </label>}
        </div>
        <div className="platform-actions">
          <button type="button" className="secondary" onClick={() => { setFocused(row); setDialog("scores"); }}>成绩与变更</button>
          {!archived && row.outcome === "NORMAL" && <button type="button" className="secondary"
            onClick={() => { setFocused(row); setDialog("work"); }}>查看答卷</button>}
          {canAssign(row) && <button type="button" className="secondary" onClick={() => {
            setFocused(row);
            setDialog("assign");
          }}>{row.activeTaskId ? "改派" : row.gradingState === "FINAL" ? "发起纠错" : "分派阅卷"}</button>}
        </div>
      </li>)}</ul>
      <PageControls page={page} label="成绩" />
    </section>
    {(dialog === "assign" || dialog === "batch") && <AssignDialog {...{ call, base, path, contextId, close, saved }}
      results={dialog === "batch" ? chosen : [focused]} />}
    {dialog === "scores" && <Dialog title={focused.candidateName + " · 成绩与变更"} close={close}>
      <div className="dialog-content question-fields">
        <ResultScores result={focused} />
        <ScoreChanges call={call} path={resultPath + "/" + id(focused.id) + "/changes"} />
      </div>
    </Dialog>}
    {dialog === "work" && <OwnerWork {...{ call, path, close }} result={focused} />}
  </>;
}

function FailedScoring({ call, path }) {
  const [visible, setVisible] = useState(false);
  const [pending, setPending] = useState("");
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const queue = path + "/submission-jobs";
  const page = useCursorPage(call, visible ? queue + "/failed" : "");

  async function recover(row) {
    setPending(row.attemptId);
    setError("");
    setMessage("");
    try {
      await call(queue + "/" + id(row.attemptId) + "/recover", {
        method: "POST", body: { recoveryRevision: row.recoveryRevision },
      });
      setMessage("已重新排队评分，可刷新成绩查看进度。");
      page.refresh();
    } catch (failure) {
      setError(failure.message);
      if (failure.status === 409) page.refresh();
    } finally {
      setPending("");
    }
  }

  return <details onToggle={(event) => setVisible(event.currentTarget.open)} className="question-subcard">
    <summary>待恢复的自动评分</summary>
    {visible && <div className="question-fields">
      <Notice error>{error}</Notice><Notice>{message}</Notice>
      {!page.busy && !page.error && !page.rows.length && <p>暂无待恢复的评分任务。</p>}
      <ul className="space-records">{page.rows.map((row) => <li key={row.attemptId}>
        <div><strong>{row.candidateName}</strong>
          <small>失败 {row.failures} 次 · {displayTime(row.failedAt)}</small>
        </div>
        <button className="secondary" type="button" disabled={Boolean(pending) || page.busy}
          onClick={() => recover(row)}>重新排队</button>
      </li>)}</ul>
      <PageControls page={page} label="评分任务" />
      <button className="secondary" type="button" disabled={page.busy || Boolean(pending)}
        onClick={page.refresh}>刷新任务</button>
    </div>}
  </details>;
}

export function ExamGrading({ call, base, exam, archived = false, back, onArchive }) {
  const path = base + "/exams/" + id(exam.id);
  const [version, setVersion] = useState(0);
  const [message, setMessage] = useState("");
  const [archiveOpen, setArchiveOpen] = useState(false);
  const ended = archived || exam.phase === "ENDED";
  const published = exam.state === "PUBLISHED";

  function saved(notice) {
    setMessage(notice || "");
    setVersion((value) => value + 1);
  }

  return <section className="platform-card question-fields">
    <div className="question-section-heading">
      <h2>{exam.title} · {archived ? "归档后纠错" : "阅卷与成绩"}</h2>
      <button type="button" className="secondary" onClick={back}>{archived ? "返回考试列表" : "返回考试详情"}</button>
    </div>
    <div className="platform-actions">
      <button type="button" className="secondary" onClick={() => saved("")}>刷新成绩</button>
      {ended && !archived && <button type="button" className="secondary" onClick={() => setArchiveOpen(true)}>归档考试</button>}
    </div>
    <Notice>{message}</Notice>
    {archived && <p>仅列出目标空间中仍可读取的成绩。归档后的纠错需要组织者和新阅卷人均可读取关联资源。</p>}
    <ResultManagement key={version} {...{ call, base, path, archived, published, saved }} contextId={exam.contextId} />
    {!archived && (published || exam.state === "INVALIDATED") && <FailedScoring {...{ call, path }} />}
    {ended && <ResultPolicy {...{ call, path }} />}
    {archiveOpen && <ArchiveDialog {...{ call, base, path }} revision={exam.revision} archived={onArchive} close={() => setArchiveOpen(false)} />}
  </section>;
}
