/** 展示个人考试成绩的基础视图。 */
import React, { useState } from "react";
import { id } from "../api";
import { ResultScores } from "../grading/ResultView";
import { Dialog, downloadFile, Notice, QuestionBody } from "../ui";
import { useResource } from "../useResource";

export function PersonalResult({ org, exam, call, close }) {
  const route = "/organizations/" + id(org.id) + "/exams/" + id(exam.id) + "/my-result";
  const resource = useResource(call, route);
  const [error, setError] = useState("");
  const result = resource.data;
  function attachment(position, file) {
    setError("");
    downloadFile(call, route + "/items/" + id(position) + "/attachments/" + id(file))
      .catch((failure) => setError(failure.message));
  }
  return <Dialog title={exam.title + " · 本人成绩"} close={close}>
    <div className="dialog-content question-fields">
      <Notice error>{resource.error || error}</Notice>
      {resource.error && <button type="button" className="secondary" onClick={resource.retry}>重新查看成绩</button>}
      {resource.loading && <p role="status">正在读取本人成绩…</p>}
      {result && <>
        <p>{result.access === "DETAILS" ? "成绩与本人作答详情" : "仅成绩"}</p>
        <ResultScores result={result.result} />
        {result.access === "DETAILS" && result.questions?.length > 0 && <section className="question-fields">
          <h3>本人作答</h3>
          {result.questions.map((item, index) => <details className="question-subcard" key={item.position}>
            <summary>{index + 1}. {item.content.title}</summary>
            {!result.answers?.[item.position] && <p>未作答</p>}
            <QuestionBody content={item.content} answer={result.answers?.[item.position]}
              attachment={(file) => attachment(item.position, file)} />
          </details>)}
        </section>}
      </>}
    </div>
  </Dialog>;
}
