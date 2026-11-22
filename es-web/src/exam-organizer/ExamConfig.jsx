import React, { useState } from "react";
import { id } from "../api";
import { Dialog, Notice, QuestionBody } from "../ui";
import { PaperQuestion } from "../papers/PaperQuestion";
import { coordinateLabel, useCursorPage } from "./model";

export function PageControls({ page, label }) {
  return <>
    <Notice error>{page.error}</Notice>
    {page.busy && <p role="status">正在读取{label}…</p>}
    {page.error && <button type="button" className="secondary" onClick={page.retry}>重试读取{label}</button>}
    {page.next && !page.error && <button type="button" className="secondary" disabled={page.busy} onClick={page.more}>加载更多{label}</button>}
  </>;
}

export function ExamPaper({ title, path, call, bound, close }) {
  const [paper, setPaper] = useState(null);
  const [error, setError] = useState("");
  const [item, setItem] = useState(null);
  React.useEffect(() => {
    const controller = new AbortController();
    call(path, { signal: controller.signal }).then((result) => {
      if (!controller.signal.aborted) setPaper(result);
    }).catch((failure) => {
      if (!controller.signal.aborted) setError(failure.message);
    });
    return () => controller.abort();
  }, [call, path]);

  if (item && bound) return <PaperQuestion title={item.content.title} content={item.content} call={call}
    endpoint={path + "/items/" + id(item.position)} close={() => setItem(null)} />;

  return <Dialog title={title} close={close}>
    <div className="dialog-content question-fields">
      <Notice error>{error}</Notice>
      {!paper && !error && <p role="status">正在读取试卷快照…</p>}
      {paper && <>
        <h3>{paper.title} · 快照 {paper.snapshotNo} · {paper.maxScore} 分</h3>
        {paper.body.items.map((entry, index) => <details key={entry.position} className="question-subcard">
          <summary>{index + 1}. {entry.content.title}</summary>
          {bound ? <button className="text-button" type="button" onClick={() => setItem(entry)}>打开题目、附件与参考答案</button>
            : <QuestionBody content={entry.content} />}
        </details>)}
      </>}
    </div>
  </Dialog>;
}

export function ExamConfig({ fields, change, contextPath, call, busy }) {
  const snapshots = useCursorPage(call, contextPath + "/snapshots");
  const coordinates = useCursorPage(call, contextPath + "/people-coordinates");
  const [preview, setPreview] = useState(false);
  const available = snapshots.rows.some((item) => item.id === fields.snapshotId);
  const selected = new Set(fields.selectors.map((coordinate) => coordinate.roleId));
  const offPage = fields.selectors.filter((coordinate) => !coordinates.rows.some((option) => option.roleId === coordinate.roleId));

  function choose(option, checked) {
    change("selectors", checked ? [...fields.selectors, { nodeId: option.nodeId, roleId: option.roleId }]
      : fields.selectors.filter((coordinate) => coordinate.roleId !== option.roleId));
  }

  return <fieldset className="question-form-reset question-fields" disabled={busy}>
    <label>考试名称<input required maxLength={200} value={fields.title} onChange={(event) => change("title", event.target.value)} /></label>
    <label>整卷快照<select required value={fields.snapshotId} onChange={(event) => change("snapshotId", event.target.value)}>
      <option value="">选择已保存的整卷快照</option>
      {fields.snapshotId && !available && <option value={fields.snapshotId}>当前草稿快照</option>}
      {snapshots.rows.map((snapshot) => <option key={snapshot.id} value={snapshot.id}>
        {snapshot.title} · 快照 {snapshot.snapshotNo} · {snapshot.maxScore} 分
      </option>)}
    </select></label>
    <div className="platform-actions">
      <PageControls page={snapshots} label="整卷快照" />
      {fields.snapshotId && <button className="secondary" type="button" onClick={() => setPreview(true)}>查看所选快照</button>}
    </div>
    {!snapshots.busy && !snapshots.error && !snapshots.rows.length && <p>请在组卷工作区保存整卷快照，或由试卷负责人交接试卷。</p>}
    {preview && <ExamPaper title="所选整卷快照" path={contextPath + "/snapshots/" + id(fields.snapshotId)} call={call} close={() => setPreview(false)} />}
    <div className="question-line">
      <label>开始时间<input type="datetime-local" step={1} required value={fields.startAt} onChange={(event) => change("startAt", event.target.value)} /></label>
      <label>结束时间<input type="datetime-local" step={1} required value={fields.endAt} onChange={(event) => change("endAt", event.target.value)} /></label>
      <label>作答时长（分钟）<input type="number" min={1} max={10080} required value={fields.durationMinutes} onChange={(event) => change("durationMinutes", event.target.value)} /></label>
    </div>
    <small>浏览器时区 {Intl.DateTimeFormat().resolvedOptions().timeZone}</small>
    <section className="question-subcard">
      <h3>候选层级和身份（已选 {selected.size} / 100）</h3>
      <p>可选择当前层级和下级的身份。同一人匹配多个身份时只计一次。</p>
      <ul className="space-records">
        {coordinates.rows.map((option) => <li key={option.roleId}><label className="exam-coordinate">
          <input type="checkbox" checked={selected.has(option.roleId)} disabled={selected.size >= 100 && !selected.has(option.roleId)}
            onChange={(event) => choose(option, event.target.checked)} />
          {coordinateLabel(option)}
        </label></li>)}
        {offPage.map((option) => <li key={option.roleId}>
          <small>已选身份 · {option.roleId}</small>
          <button type="button" className="text-button" onClick={() => choose(option, false)}>移除此身份</button>
        </li>)}
      </ul>
      <PageControls page={coordinates} label="候选身份" />
      {!coordinates.busy && !coordinates.error && !coordinates.rows.length && <p>此层级下没有可选身份。</p>}
    </section>
  </fieldset>;
}
