/** 展示分数、评分明细及当前发布状态。 */
import React from "react";
import { id } from "../api";
import { displayTime } from "../exam-organizer/model";
import { ContentFields } from "../questions/ContentFields";
import { answerFiles } from "../questions/content";
import { Notice, PageControls, QuestionBody } from "../ui";
import { useCursorPage } from "../useCursorPage";

export const kinds = { GRADE: "阅卷", CORRECTION: "纠错" };
export const taskStates = { ACTIVE: "待处理", COMPLETED: "已完成", REPLACED: "已改派", CANCELLED: "已取消" };
const resultStates = { FINAL: "已定稿", PARTIAL: "部分评分", PENDING: "待评分" };
const marks = { AUTO: "自动评分", MANUAL: "人工评分", PENDING: "待评分" };
export const scoreMarkLabel = (mark) => marks[mark] || mark;

export const scoreLabel = (value) => value == null ? "未评分" : String(value);

export function resultStatus(result) {
  if (result.outcome === "ABSENT") return "缺考";
  if (result.outcome === "CANCELLED") return "已取消";
  return resultStates[result.gradingState];
}

export function ResultHeading({ result }) {
  return <p>
    {result.candidateName && <strong>{result.candidateName} · </strong>}
    {resultStatus(result)}
    {result.totalScore != null ? ` · ${result.totalScore} / ${result.maxScore} 分` : ` · 满分 ${result.maxScore}`}
    {result.outcome === "NORMAL" && result.totalScore == null && ` · 已评 ${result.partialScore} 分`}
    {result.corrected && " · 已更正"}
    {result.activeTaskId && ` · 已分派给 ${result.activeGraderName || "阅卷人"}`}
  </p>;
}

export function ResultScores({ result }) {
  return <div className="question-fields">
    <ResultHeading result={result} />
    <ul className="space-records">{result.items.map((item) => <li key={JSON.stringify([item.position, item.leafKey])}>
      <div><strong>{item.position} · {item.leafKey}</strong>
        <small>{scoreMarkLabel(item.mark)}{item.comment && " · " + item.comment}</small></div>
      <span>{scoreLabel(item.earnedScore)} / {item.maxScore}</span>
    </li>)}</ul>
  </div>;
}

export function ScoreChanges({ call, path }) {
  const page = useCursorPage(call, path);
  return <section className="question-subcard">
    <h3>评分变更记录</h3>
    {!page.rows.length && !page.busy && !page.error && <p>暂无记录。</p>}
    <ul className="space-records">{page.rows.map((row) => <li key={row.id}>
      <div><strong>{row.position} · {row.leafKey} · {scoreLabel(row.oldScore)} → {scoreLabel(row.newScore)}</strong>
        <small>{displayTime(row.createdAt)} · 修订 {row.resultRevision}</small>
        {row.oldComment !== row.newComment && <small>评语由「{row.oldComment || "空"}」变为「{row.newComment || "空"}」</small>}
        {row.reason && <small>理由 · {row.reason}</small>}
      </div>
    </li>)}</ul>
    <PageControls page={page} label="评分记录" />
  </section>;
}

export function WorkQuestions({ work, attachment, scoreFields }) {
  const byPosition = new Map();
  for (const item of work.result.items) {
    if (!byPosition.has(item.position)) byPosition.set(item.position, []);
    byPosition.get(item.position).push(item);
  }
  return Array.from(byPosition, ([position, items], index) => {
    const ref = work.references[position];
    const pending = items.filter((item) => item.earnedScore == null).length;
    const automatic = items.filter((item) => item.mark === "AUTO").length;
    const status = [pending && `${pending} 项待评分`, automatic && `${automatic} 项自动评分`]
      .filter(Boolean).join(" · ") || "已评分";
    return <details className="question-subcard" key={position} open={index === 0 || undefined}>
      <summary>{index + 1}. {ref?.title || position} · {status}</summary>
      {ref && <div className="question-fields">
        <h4>考生作答</h4>
        {work.answers[position] == null && <Notice>此题未作答。</Notice>}
        <QuestionBody content={ref} answer={work.answers[position]}
          attachment={attachment && ((file) => attachment(position, file, false))} />
        <details>
          <summary>参考答案与解析</summary>
          <fieldset className="question-form-reset" disabled><ContentFields content={ref} change={() => {}} /></fieldset>
          {attachment && Array.from(new Set(answerFiles(ref))).map((file, number) =>
            <button type="button" className="text-button" key={file} onClick={() => attachment(position, file, true)}>
              下载答案附件 {number + 1}
            </button>)}
        </details>
      </div>}
      {scoreFields?.(items, index + 1)}
    </details>;
  });
}

export const itemAttachment = (path, position, file, answer) =>
  path + "/items/" + id(position) + "/attachments/" + id(file) + (answer ? "?answer=true" : "");
