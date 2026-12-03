/** 在可访问场次和阅卷工作区间切换。 */
import React, { useState } from "react";
import { ClipboardList } from "lucide-react";
import { id } from "../api";
import { Dialog, Notice, PageControls } from "../ui";
import { useCursorPage } from "../useCursorPage";
import { useResource } from "../useResource";
import { displayTime } from "../exam-organizer/model";
import { GradeTask } from "./GradeTask";
import { kinds, ResultScores, taskStates } from "./ResultView";

function RecordResult({ call, path, close }) {
  const resource = useResource(call, path);
  return <Dialog title="阅卷记录关联成绩" close={close}>
    <div className="dialog-content">
      <Notice error>{resource.error}</Notice>
      {resource.loading && <p role="status">正在校验成绩访问资格…</p>}
      {resource.data && <><h3>{resource.data.examTitle}</h3><ResultScores result={resource.data} /></>}
    </div>
  </Dialog>;
}

function GradingList({ call, base, tab, open, openRecord }) {
  const records = tab === "records";
  const label = records ? "阅卷记录" : "我的任务";
  const page = useCursorPage(call, base + "/" + tab);
  return <section className="platform-card">
    <h2>{label}</h2>
    {records && <p>记录指向当前成绩。查看正文时按当前资格校验。</p>}
    <ul className="space-records">{page.rows.map((row) => <li key={row.id}>
      <div><strong>{row.examTitle}</strong><small>{kinds[row.kind]} · {records
        ? `${displayTime(row.completedAt)} · 提交修订 ${row.submittedResultRevision}`
        : taskStates[row.state]}</small></div>
      {records ? <button type="button" className="secondary" onClick={() => openRecord(row.id)}>查看关联成绩</button>
        : row.state === "ACTIVE" && <button className="secondary" type="button" onClick={() => open(row.id)}>打开任务</button>}
    </li>)}</ul>
    {!page.busy && !page.error && !page.rows.length && <p>暂无{label}。</p>}
    <PageControls page={page} label={label} />
  </section>;
}

export function GradingWorkspace({ org, call, reportUnsaved }) {
  const base = "/organizations/" + id(org.id) + "/grading";
  const [tab, setTab] = useState("tasks");
  const [task, setTask] = useState("");
  const [record, setRecord] = useState("");
  const [receipt, setReceipt] = useState(null);

  return <div className="content management-content">
    <header className="page-heading"><div><h1><ClipboardList size={25} /> 阅卷工作台</h1><p>{org.name}</p></div></header>
    {receipt && <Notice>已完成{kinds[receipt.kind]}。完成记录已保存，成绩修订 {receipt.submittedResultRevision}。</Notice>}
    {task ? <GradeTask path={base + "/tasks/" + id(task)} {...{ call, reportUnsaved }}
      close={() => setTask("")} complete={(result) => {
        setTask("");
        setTab("records");
        setReceipt(result);
      }} /> : <>
      <div className="platform-actions">
        <button className="secondary" type="button" aria-pressed={tab === "tasks"} onClick={() => setTab("tasks")}>我的任务</button>
        <button className="secondary" type="button" aria-pressed={tab === "records"} onClick={() => setTab("records")}>阅卷记录</button>
      </div>
      <GradingList key={tab} {...{ call, base, tab }} open={(value) => { setReceipt(null); setTask(value); }} openRecord={setRecord} />
      {record && <RecordResult call={call} path={base + "/records/" + id(record) + "/result"} close={() => setRecord("")} />}
    </>}
  </div>;
}
