/** 在服务端允许时显示练习反馈。 */
import React, { useState } from "react";
import { id } from "../api";
import { ContentFields } from "../questions/ContentFields";
import { answerFiles } from "../questions/content";
import { Dialog, downloadFile, Notice, QuestionBody, questionPath } from "../ui";
import { useResource } from "../useResource";
import { mergeFeedback } from "./model";

export function LearningFeedback({ call, org, route, source, feedback, close }) {
  const item = route + "/items/" + id(source.position);
  const origin = useResource(call, item + "/source");
  const reference = useResource(call, feedback ? item + "/feedback" : null);
  const [error, setError] = useState("");
  const question = origin.data?.content;
  const full = question && reference.data && mergeFeedback(question, reference.data);

  function download(path) {
    setError("");
    downloadFile(call, path).catch((failure) => setError(failure.message));
  }

  return <Dialog title={feedback ? `第 ${source.position} 题 · 评分反馈` : `第 ${source.position} 题 · 来源版本`} close={close}>
    <div className="dialog-content question-fields">
      <Notice error>{origin.error || reference.error || error}</Notice>
      {(origin.loading || reference.loading) && <p role="status">正在读取题目…</p>}
      {question && <>
        <h3>{question.title} · v{origin.data.versionNo}</h3>
        <QuestionBody content={question} attachment={(file) => download(questionPath(org.id, source) +
          "/versions/" + id(source.versionId) + "/attachments/" + id(file))} />
      </>}
      {full && <section className="question-subcard">
        <h3>参考答案与解析</h3>
        <fieldset className="question-form-reset" disabled><ContentFields content={full} change={() => {}} /></fieldset>
        {Array.from(new Set(answerFiles(full))).map((file, index) => <button key={file} type="button" className="text-button"
          onClick={() => download(item + "/feedback/attachments/" + id(file))}>下载答案附件 {index + 1}</button>)}
      </section>}
    </div>
  </Dialog>;
}

export function SessionReview({ call, org, path, close }) {
  const resource = useResource(call, path);
  const [error, setError] = useState("");
  const session = resource.data;
  return <Dialog title="本次学习作答" close={close}>
    <div className="dialog-content question-fields">
      <Notice error>{resource.error || error}</Notice>
      {resource.loading && <p role="status">正在读取作答详情…</p>}
      {session?.record.sources.map((source) => <details className="question-subcard" key={source.position}>
        <summary>{source.position}. {session.questions[source.position].title}</summary>
        {!session.answers[source.position] && <p>未作答</p>}
        <QuestionBody content={session.questions[source.position]} answer={session.answers[source.position]}
          attachment={(file) => downloadFile(call, questionPath(org.id, source) + "/versions/" + id(source.versionId) +
            "/attachments/" + id(file)).catch((failure) => setError(failure.message))} />
      </details>)}
    </div>
  </Dialog>;
}
