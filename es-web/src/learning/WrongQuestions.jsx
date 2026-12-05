/** 个人错题的入口及回看界面，原题通过现有题库版本接口读取。 */
import React, { useState } from "react";
import { NotebookPen } from "lucide-react";
import { id } from "../api";
import { displayTime } from "../exam-organizer/model";
import { Dialog, Notice, PageControls, QuestionBody, downloadFile, questionPath } from "../ui";
import { useCursorPage } from "../useCursorPage";
import { useResource } from "../useResource";

const notebook = (org) => "/organizations/" + id(org) + "/learning/wrong-questions";
const sources = { LEARNING: "个人练习 / 自测", QUIZ: "课堂小测", EXAM: "正式考试" };

export const hasWrongScore = (marks) => marks?.some((item) => item.earnedScore != null && item.earnedScore < item.maxScore);

export function MarkWrongButton({ call, org, source, activityId, attemptId, position }) {
  const [status, setStatus] = useState("");
  const [error, setError] = useState("");

  async function mark() {
    setStatus("saving");
    setError("");
    try {
      await call(notebook(org), { method: "POST", body: { source, activityId, attemptId, position } });
      setStatus("saved");
    } catch (failure) {
      setError(failure.message);
      setStatus("");
    }
  }

  return <div>
    <button type="button" className="secondary" disabled={Boolean(status)} onClick={mark}>
      {status === "saved" ? "已标记错题" : status === "saving" ? "正在标记…" : "标记错题"}
    </button>
    <Notice error>{error}</Notice>
  </div>;
}

function AnswerValues({ answer }) {
  return <ul>
    {answer.optionId != null && <li>选项 {answer.optionId}</li>}
    {answer.optionIds?.length > 0 && <li>选项 {answer.optionIds.join("、")}</li>}
    {answer.value != null && <li>{answer.value ? "正确" : "错误"}</li>}
    {answer.text != null && <li className="answer-text">{answer.text}</li>}
    {Object.entries(answer.blanks || {}).map(([key, value]) =>
      <li key={key}>填空 {key} · {value}</li>)}
    {answer.order?.length > 0 && <li>作答顺序 {answer.order.join(" → ")}</li>}
    {answer.pairs?.map((pair) => <li key={pair.leftId}>{pair.leftId} → {pair.rightId}</li>)}
    {Object.entries(answer.children || {}).map(([key, child]) => child &&
      <li key={key}>子题 {key}<AnswerValues answer={child} /></li>)}
  </ul>;
}

function NotebookDetail({ call, org, detail, path, changed, close }) {
  const [record, setRecord] = useState(detail.record);
  const [note, setNote] = useState(record.note);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const [busy, setBusy] = useState(false);
  const ref = detail.reference;
  const versionPath = ref ? questionPath(org, ref) + "/versions/" + id(ref.versionId) : "";
  const version = useResource(call, versionPath);

  async function save(event) {
    event.preventDefault();
    setBusy(true);
    setError("");
    setMessage("");
    try {
      setRecord(await call(path + "/note", { method: "PATCH", body: { note, revision: record.revision } }));
      changed();
      setMessage("备注已保存。");
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  async function remove() {
    if (!window.confirm("确定移除这条错题记录？")) return;
    setBusy(true);
    try {
      await call(path, { method: "DELETE" });
      changed();
      close();
    } catch (failure) {
      setError(failure.message);
      setBusy(false);
    }
  }

  function attachment(file) {
    downloadFile(call, versionPath + "/attachments/" + id(file)).catch((failure) => setError(failure.message));
  }

  return <>
    <p>{sources[record.source]} · 题位 {record.position} · {record.earnedScore} / {record.maxScore} 分</p>
    <Notice error>{error || version.error}</Notice>
    <Notice>{message}</Notice>
    <section className="question-subcard question-fields">
      <h3>原作答</h3>
      {!detail.answerAvailable ? <p>原作答当前不可用。</p> : detail.answer == null ? <p>未作答。</p>
        : !ref?.matchesAttempt || !version.data ? <AnswerValues answer={detail.answer} /> : null}
      {version.loading && <p role="status">正在读取题目引用…</p>}
      {!ref && <p>原题引用当前不可访问。</p>}
      {version.data && <>
        <h4>{version.data.content.title} · 题库版本 {version.data.versionNo}</h4>
        {!ref.matchesAttempt && <p>该引用指向题库来源，作答以原答卷为准。</p>}
        <QuestionBody content={version.data.content} answer={ref.matchesAttempt ? detail.answer : null}
          attachment={attachment} />
      </>}
    </section>
    <form className="question-fields" onSubmit={save}>
      <label>备注与订正<textarea value={note} maxLength={2000} rows={5} onChange={(event) => setNote(event.target.value)} /></label>
      <div className="platform-actions">
        <button className="primary" type="submit" disabled={busy || note === record.note}>保存备注</button>
        <button className="text-button" type="button" disabled={busy} onClick={remove}>移除错题</button>
      </div>
    </form>
  </>;
}

function WrongQuestionDialog({ call, org, path, changed, close }) {
  const resource = useResource(call, path);
  return <Dialog title="错题详情" close={close}>
    <div className="dialog-content question-fields">
      <Notice error>{resource.error}</Notice>
      {resource.loading && <p role="status">正在读取错题…</p>}
      {resource.data && <NotebookDetail {...{ call, org, path, changed, close }} detail={resource.data} />}
    </div>
  </Dialog>;
}

export function WrongQuestions({ org, call }) {
  const path = notebook(org.id);
  const page = useCursorPage(call, path);
  const [selected, setSelected] = useState(null);
  return <div className="content management-content">
    <header className="page-heading"><div><h1><NotebookPen size={25} /> 错题本</h1><p>{org.name}</p></div></header>
    <section className="platform-card">
      {!page.busy && !page.error && !page.rows.length && <p>还没有标记的错题。</p>}
      <ul className="space-records">{page.rows.map((row) => <li key={row.id}>
        <div><strong>{sources[row.source]} · 题位 {row.position}</strong>
          <small>{row.earnedScore} / {row.maxScore} 分 · {displayTime(row.createdAt)}{row.note && " · " + row.note}</small></div>
        <button className="secondary" type="button" onClick={() => setSelected(row.id)}>查看错题</button>
      </li>)}</ul>
      <PageControls page={page} label="错题" />
    </section>
    {selected && <WrongQuestionDialog call={call} org={org.id} path={path + "/" + id(selected)}
      changed={page.refresh} close={() => setSelected(null)} />}
  </div>;
}
