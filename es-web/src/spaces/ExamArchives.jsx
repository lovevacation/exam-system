/** 查看空间中的考试归档及相关记录。 */
import React, { useState } from "react";
import { id } from "../api";
import { displayTime, participation } from "../exam-organizer/model";
import { ResultScores, itemAttachment } from "../grading/ResultView";
import { Dialog, downloadFile, Notice, PageControls, QuestionBody } from "../ui";
import { useCursorPage } from "../useCursorPage";
import { useResource } from "../useResource";

function Rosters({ call, path, canMaintain, refresh }) {
  const page = useCursorPage(call, path);
  const [selected, setSelected] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function remove(row) {
    if (!window.confirm(`从空间移除「${row.title}」的名单入口？考试记录和成绩会保留。`)) return;
    setError("");
    setBusy(true);
    try {
      await call(path + "/" + id(row.id) + "/roster", { method: "DELETE" });
      refresh();
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  return <>
    <Notice error>{error}</Notice>
    <ul className="space-records">{page.rows.map((row) => <li key={row.id}>
      <strong>{row.title}</strong>
      <div className="platform-actions">
        <button type="button" className="secondary" disabled={busy} onClick={() => setSelected(row)}>查看冻结名单</button>
        {canMaintain && <button type="button" className="text-button" disabled={busy} onClick={() => remove(row)}>移除名单入口</button>}
      </div>
    </li>)}</ul>
    {!page.rows.length && !page.busy && !page.error && <p>此空间没有归档名单入口。</p>}
    <PageControls page={page} label="归档名单" />
    {selected && <RosterDialog call={call} title={selected.title} path={path + "/" + id(selected.id) + "/roster"}
      close={() => setSelected(null)} />}
  </>;
}

function RosterDialog({ call, title, path, close }) {
  const page = useCursorPage(call, path);
  return <Dialog title={title + " · 冻结名单"} close={close}>
    <div className="dialog-content">
      <ul className="space-records">{page.rows.map((row) =>
        <li key={row.id}><strong>{row.memberName}</strong><span>{participation[row.participation] || row.participation}</span></li>)}</ul>
      <PageControls page={page} label="考生" />
    </div>
  </Dialog>;
}

export function ExamArchives({ call, path, canMaintain }) {
  const [open, setOpen] = useState(false);
  const [version, setVersion] = useState(0);
  return <section className="platform-card exam-archive-list">
    <details onToggle={(event) => setOpen(event.currentTarget.open)}>
      <summary>正式考试归档名单</summary>
      {open && <Rosters key={version} call={call} path={path + "/exam-archives"} canMaintain={canMaintain}
        refresh={() => setVersion((value) => value + 1)} />}
    </details>
  </section>;
}

// 独立答卷引用返回原始答案坐标，不读取另一份未授权的快照引用。
function StoredAnswer({ answer }) {
  if (!answer) return <span>未作答</span>;
  return <div className="question-fields">
    {answer.text != null && <p className="answer-text">{answer.text}</p>}
    {answer.value != null && <p>{answer.value ? "正确" : "错误"}</p>}
    {answer.optionId != null && <p>选项 · {answer.optionId}</p>}
    {answer.optionIds && <p>选项 · {answer.optionIds.join("、")}</p>}
    {answer.order && <p>顺序 · {answer.order.join(" → ")}</p>}
    {answer.blanks && <ul>{Object.entries(answer.blanks).map(([key, value]) => <li key={key}>{key} · {value}</li>)}</ul>}
    {answer.pairs && <ul>{answer.pairs.map(({ leftId, rightId }) => <li key={leftId}>{leftId} → {rightId}</li>)}</ul>}
    {answer.children && Object.entries(answer.children).map(([key, value]) => <section className="question-subcard" key={key}>
      <h4>{key}</h4><StoredAnswer answer={value} />
    </section>)}
  </div>;
}

export function ExamResource({ call, path, row, close }) {
  const resource = useResource(call, path);
  const [error, setError] = useState("");
  const data = resource.data;
  return <Dialog title={data?.examTitle || data?.title || { RESULT: "归档成绩", ATTEMPT: "归档答卷", SNAPSHOT: "归档试卷" }[row.type]} close={close}>
    <div className="dialog-content question-fields">
      <Notice error>{resource.error || error}</Notice>
      {resource.loading && <p role="status">正在读取归档资源…</p>}
      {data && row.type === "RESULT" && <ResultScores result={data} />}
      {data && row.type === "ATTEMPT" && (Object.keys(data).length ? Object.entries(data).map(([position, answer]) =>
        <section className="question-subcard" key={position}><h3>题位 {position}</h3><StoredAnswer answer={answer} /></section>
      ) : <p>答卷无作答内容。</p>)}
      {data && row.type === "SNAPSHOT" && <>
        <p>快照 {data.snapshotNo} · {data.maxScore} 分 · {displayTime(data.createdAt)}</p>
        {data.body.items.map((item, index) => <details className="question-subcard" key={item.position}>
          <summary>{index + 1}. {item.content.title}</summary>
          <QuestionBody content={item.content} attachment={(file) =>
            downloadFile(call, itemAttachment(path, item.position, file, false)).catch((failure) => setError(failure.message))} />
        </details>)}
      </>}
    </div>
  </Dialog>;
}
