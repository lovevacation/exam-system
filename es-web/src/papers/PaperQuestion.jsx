/** 显示组卷编辑中的题面与题型信息。 */
import React, { useEffect, useState } from "react";
import { id } from "../api";
import { ContentFields } from "../questions/ContentFields";
import { answerFiles } from "../questions/content";
import { Dialog, downloadFile, Notice, QuestionBody } from "../ui";

export function PaperQuestion({ title, content, call, endpoint, source = false, close }) {
  const [view, setView] = useState(content);
  const [answers, setAnswers] = useState(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!source) return;
    const controller = new AbortController();
    call(endpoint + "/source", { signal: controller.signal })
      .then((result) => { if (!controller.signal.aborted) setView(result.content); })
      .catch((failure) => { if (!controller.signal.aborted) setError(failure.message); });
    return () => controller.abort();
  }, [call, endpoint, source]);

  function download(file, answer = false) {
    downloadFile(call, endpoint + "/attachments/" + id(file) + (answer ? "?answer=true" : ""))
      .catch((failure) => setError(failure.message));
  }

  async function openAnswers() {
    if (answers) {
      setAnswers(null);
      return;
    }
    setBusy(true);
    setError("");
    try {
      setAnswers(await call(endpoint + "/reference-answer"));
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Dialog title={title} close={close}>
      <div className="dialog-content question-fields">
        <Notice error>{error}</Notice>
        {view ? <>
          <h3>{view.title}</h3>
          <QuestionBody content={view} attachment={source ? undefined : download} />
          {!source && <button className="secondary" type="button" disabled={busy} onClick={openAnswers}>
            {answers ? "隐藏参考答案" : "查看参考答案"}
          </button>}
          {answers && <section className="question-subcard">
            <h3>参考答案与解析</h3>
            <fieldset className="question-form-reset" disabled>
              <ContentFields content={answers} change={() => {}} />
            </fieldset>
            {Array.from(new Set(answerFiles(answers))).map((file, index) =>
              <button type="button" className="text-button" key={file} onClick={() => download(file, true)}>
                下载答案附件 {index + 1}
              </button>
            )}
          </section>}
        </> : !error && <p role="status">正在读取原题…</p>}
      </div>
    </Dialog>
  );
}
