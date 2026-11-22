import React, { useEffect, useState } from "react";
import { id, query } from "../api";
import { types } from "../data";
import { downloadFile, QuestionBody, Notice } from "../ui";
import { ContentFields } from "./ContentFields";

const PAGE_SIZE = 20;

function answerFiles(content) {
  const files = content.solution?.attachments || [];
  return [...files, ...(content.body?.children || []).flatMap((item) => answerFiles(item.content))];
}

export function VersionPanel({ path, call, row, canEdit, openEditor, allowAnswers = false, onVersion }) {
  const [versionId, setVersion] = useState(row.versionId);
  const [previous, setPrevious] = useState([0]);
  const [versions, setVersions] = useState([]);
  const [view, setView] = useState(null);
  const [answers, showAnswers] = useState(false);
  const [error, setError] = useState("");
  const [historyError, setHistoryError] = useState("");
  const cursor = previous.at(-1);

  useEffect(() => {
    const controller = new AbortController();
    setHistoryError("");
    setVersions([]);
    call(path + "/versions" + query({ after: cursor, limit: PAGE_SIZE }), { signal: controller.signal })
      .then((entries) => { if (!controller.signal.aborted) setVersions(entries); })
      .catch((failure) => { if (!controller.signal.aborted) setHistoryError(failure.message); });
    return () => controller.abort();
  }, [call, cursor, path]);

  useEffect(() => {
    const controller = new AbortController();
    setView(null);
    setError("");
    const route = answers ? path + "/maintenance" + query({ version: versionId }) : path + "/versions/" + id(versionId);
    call(route, { signal: controller.signal })
      .then((entry) => { if (!controller.signal.aborted) setView(entry); })
      .catch((failure) => { if (!controller.signal.aborted) setError(failure.message); });
    return () => controller.abort();
  }, [answers, call, path, versionId]);

  function download(file, answer = false) {
    const url = path + "/versions/" + id(view.versionId) + "/attachments/" + id(file) + (answer ? "?answer=true" : "");
    downloadFile(call, url).catch((failure) => setError(failure.message));
  }

  return (
    <div className="question-fields question-version">
      <div className="question-section-heading">
        <div>
          <h3>{view?.content.title || row.title || "历史版本"}</h3>
          {view && <small>{types[view.content.type]} · v{view.versionNo}</small>}
        </div>
        {canEdit && openEditor && <button className="secondary" type="button" onClick={() => openEditor(row)}>维护此题</button>}
      </div>
      <div className="question-line">
        <label>查看版本<select value={versionId} onChange={(event) => {
          const next = event.target.value;
          setVersion(next);
          onVersion?.(next);
        }}>
          {!versions.some((item) => item.id === versionId) && <option value={versionId}>v{view?.versionNo || row.versionNo || "—"}</option>}
          {versions.map((item) => <option key={item.id} value={item.id}>v{item.versionNo} · {item.title}</option>)}
        </select></label>
        {allowAnswers && <button className="secondary" type="button" onClick={() => showAnswers(!answers)}>
          {answers ? "隐藏答案与解析" : "查看答案与解析"}
        </button>}
      </div>
      {(previous.length > 1 || versions.length === PAGE_SIZE) && <div className="platform-actions">
        <button className="secondary" type="button" disabled={previous.length === 1} onClick={() => setPrevious((items) => items.slice(0, -1))}>上一页版本</button>
        <button className="secondary" type="button" disabled={versions.length !== PAGE_SIZE} onClick={() =>
          setPrevious((items) => [...items, versions.at(-1).versionNo])}>下一页版本</button>
      </div>}
      <Notice error>{historyError}</Notice>
      <Notice error>{error}</Notice>
      {!view && !error && <p role="status">正在读取题目…</p>}
      {view && <>
        <QuestionBody content={view.content} attachment={download} />
        {answers && <section className="question-subcard">
          <h3>答案与解析</h3>
          <fieldset className="question-form-reset" disabled>
            <ContentFields content={view.content} change={() => {}} />
          </fieldset>
          {Array.from(new Set(answerFiles(view.content))).map((file, index) =>
            <button type="button" className="text-button" key={file} onClick={() => download(file, true)}>
              下载答案附件 {index + 1}
            </button>
          )}
        </section>}
      </>}
    </div>
  );
}
