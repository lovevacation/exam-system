/** 组合题库列表、草稿和题目维护流转。 */
import React, { useEffect, useState } from "react";
import { ArrowLeft, FilePenLine, Plus } from "lucide-react";
import { id, query } from "../api";
import { types } from "../data";
import { Notice } from "../ui";
import { DraftEditor } from "./DraftEditor";
import { QuestionMaintenance } from "./QuestionMaintenance";
import { TargetFields, targetValues } from "./TargetFields";
import { useIdempotentPost } from "../useIdempotentPost";

export function QuestionWorkspace({ org, call, go, editingQuestion, reportUnsaved, canEditQuestions }) {
  const base = "/organizations/" + id(org.id);
  const [row, setRow] = useState(editingQuestion);
  const [draft, setDraft] = useState(null);
  const [spaces, setSpaces] = useState([]);
  const [drafts, setDrafts] = useState([]);
  const [cursor, setCursor] = useState(null);
  const [version, setVersion] = useState(0);
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const [targetUnavailable, setTargetUnavailable] = useState(false);
  const draftRequest = useIdempotentPost(call);

  useEffect(() => {
    if (!canEditQuestions) return;
    const controller = new AbortController();
    const options = { signal: controller.signal };
    setLoading(true);
    async function writableSpaces() {
      let after = "";
      const result = [];
      do {
        const page = await call(base + "/spaces" + query({ after, limit: 100 }), options);
        result.push(...page.items.filter((item) => item.effectiveLevel >= 2).map((item) => ({
          ...item.space, level: item.effectiveLevel,
        })));
        after = page.nextCursor;
      } while (after);
      return result;
    }
    Promise.all([writableSpaces(), call(base + "/question-drafts?limit=20", options)])
      .then(([targets, page]) => {
        if (controller.signal.aborted) return;
        setSpaces(targets);
        setDrafts(page.items);
        setCursor(page.nextCursor);
      })
      .catch((failure) => { if (!controller.signal.aborted) setError(failure.message); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [base, call, canEditQuestions, version]);

  async function run(operation) {
    setError("");
    setMessage("");
    setBusy(true);
    try {
      await operation();
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  function create(event) {
    event.preventDefault();
    const values = new FormData(event.currentTarget);
    run(async () => {
      const created = await draftRequest(base + "/question-drafts", {
        type: values.get("type"), ...targetValues(values),
      });
      setRow(null);
      setDraft(created);
    });
  }

  function loadMore() {
    run(async () => {
      const page = await call(base + "/question-drafts" + query({ after: cursor, limit: 20 }));
      setDrafts((current) => [...current, ...page.items]);
      setCursor(page.nextCursor);
    });
  }

  function closeDraft() {
    setDraft(null);
    setVersion((value) => value + 1);
  }

  function onCompleted(saved, completed) {
    setMessage("已发布题目版本。");
    setRow({ ...completed, spaceId: saved.targetSpaceId });
    closeDraft();
  }

  const targetName = (spaceId) => spaces.find((space) => space.id === spaceId)?.name || "目标空间";
  return (
    <div className="content management-content question-workspace">
      <header className="page-heading">
        <div><h1><FilePenLine size={26} /> 题目编辑</h1><p>{org.name}</p></div>
        <button className="secondary" type="button" onClick={() => go("bank")}><ArrowLeft size={17} /> 返回题库</button>
      </header>
      <Notice error>{error}</Notice>
      <Notice>{message}</Notice>
      {!canEditQuestions && <Notice>当前机构身份没有题库维护资格。</Notice>}
      {canEditQuestions && draft && <DraftEditor key={draft.id} initial={draft} {...{ base, call, spaces, reportUnsaved }}
        close={closeDraft} completed={onCompleted} />}
      {canEditQuestions && row && !draft && <QuestionMaintenance key={row.refId} {...{ org, row, base, call, spaces, reportUnsaved, draftRequest }}
        openDraft={setDraft} close={() => { setRow(null); setMessage(""); }} />}
      {canEditQuestions && !row && !draft && (
        <div className="management-forms">
          <form className="platform-card" onSubmit={create}>
            <h2>新建题目</h2>
            <fieldset className="question-form-reset" disabled={busy || loading || !spaces.length}>
              <label>题型<select name="type">
                {Object.entries(types).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
              </select></label>
              <TargetFields {...{ base, call, spaces }} setUnavailable={setTargetUnavailable} />
              <button className="primary" disabled={targetUnavailable}><Plus size={16} /> 创建草稿</button>
            </fieldset>
            {!loading && !spaces.length && <p>暂无具备维护档位的空间。</p>}
          </form>
          <section className="platform-card">
            <h2>我的草稿</h2>
            {loading && <p role="status">正在读取草稿…</p>}
            {!loading && !error && !drafts.length && <p>暂无可编辑草稿。</p>}
            <ul className="space-records">
              {drafts.map((item) => <li key={item.id}>
                <div><strong>{item.content?.title || "未命名"}</strong>
                  <small>{types[item.content?.type]} · {targetName(item.targetSpaceId)}</small></div>
                <button className="secondary" type="button" disabled={busy || loading} onClick={() => run(async () => {
                  const current = await call(base + "/question-drafts/" + id(item.id));
                  if (current.content) setDraft(current);
                  else {
                    setVersion((value) => value + 1);
                    setMessage("草稿已经结束。");
                  }
                })}>继续编辑</button>
              </li>)}
            </ul>
            {cursor && <button className="secondary" type="button" disabled={busy || loading} onClick={loadMore}>加载更多草稿</button>}
            {error && <button className="secondary" type="button" disabled={busy || loading} onClick={() => {
              setError("");
              setVersion((value) => value + 1);
            }}>刷新列表</button>}
          </section>
        </div>
      )}
    </div>
  );
}
