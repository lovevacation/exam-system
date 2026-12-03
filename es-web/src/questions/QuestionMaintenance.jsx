/** 集中提供单题维护、复制和版本操作。 */
import React, { useEffect, useState } from "react";
import { id } from "../api";
import { Dialog, Notice, questionPath } from "../ui";
import { TargetFields, targetValues } from "./TargetFields";
import { VersionPanel } from "./VersionPanel";

export function QuestionMaintenance({ org, row, base, call, spaces, openDraft, close, reportUnsaved, draftRequest }) {
  const [maintained, setMaintained] = useState(null);
  const [refresh, setRefresh] = useState(0);
  const [selectedVersion, setVersion] = useState("");
  const [modal, setModal] = useState("");
  const [targetUnavailable, setTargetUnavailable] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const path = questionPath(org.id, row);
  const source = spaces.find((space) => space.id === row.spaceId);

  useEffect(() => {
    const controller = new AbortController();
    call(path + "/maintenance", { signal: controller.signal })
      .then((result) => { if (!controller.signal.aborted) setMaintained(result); })
      .catch((failure) => { if (!controller.signal.aborted) setError(failure.message); });
    return () => controller.abort();
  }, [call, path, refresh]);

  useEffect(() => {
    reportUnsaved(busy);
    return () => reportUnsaved(false);
  }, [busy, reportUnsaved]);

  async function run(work) {
    setBusy(true);
    setError("");
    setNotice("");
    try {
      await work();
    } catch (failure) {
      setError(failure.message);
      if (failure.status === 409) setRefresh((value) => value + 1);
    } finally {
      setBusy(false);
    }
  }

  function edit() {
    run(async () => {
      const draft = maintained.activeDraftId
        ? await call(base + "/question-drafts/" + id(maintained.activeDraftId))
        : await draftRequest(path + "/edit", { revision: maintained.questionRevision });
      openDraft(draft);
    });
  }

  function changeState() {
    const retiring = maintained.state === "ACTIVE";
    if (!window.confirm(retiring ? "停用此题？历史版本仍可查看。" : "恢复此题用于后续业务？")) return;
    run(async () => {
      await call(path + "/state", {
        method: "POST",
        body: { revision: maintained.questionRevision, state: retiring ? "RETIRED" : "ACTIVE" },
      });
      setNotice(retiring ? "题目已停用。" : "题目已恢复。");
      setRefresh((value) => value + 1);
    });
  }

  function submitModal(event) {
    event.preventDefault();
    const values = new FormData(event.currentTarget);
    run(async () => {
      let draft;
      if (modal === "takeover") {
        draft = await call(base + "/question-drafts/" + id(maintained.activeDraftId) + "/takeover", {
          method: "POST",
          body: {
            revision: maintained.activeDraftRevision,
            reason: values.get("reason"),
            replacementSpaceId: values.has("replaceSource") ? row.spaceId : null,
            replacementRefId: values.has("replaceSource") ? row.refId : null,
          },
        });
      } else {
        draft = await draftRequest(base + "/question-drafts/copy", {
          sourceSpaceId: row.spaceId, sourceRefId: row.refId,
          versionId: selectedVersion || maintained.versionId, ...targetValues(values),
        });
      }
      openDraft(draft);
    });
  }

  function show(mode) {
    setError("");
    setModal(mode);
  }

  return (
    <section className="platform-card question-editor">
      <header className="question-section-heading">
        <div><h2>题目维护</h2><p>{source?.name || "当前来源空间"}{maintained && (maintained.state === "RETIRED" ? " · 已停用" : " · 已发布")}</p></div>
        <button className="secondary" type="button" disabled={busy} onClick={close}>返回列表</button>
      </header>
      <Notice error>{error}</Notice>
      <Notice>{notice}</Notice>
      {maintained ? <>
        <div className="platform-actions question-maintenance-actions">
          {maintained.state === "ACTIVE" && <>
            <button className="primary" type="button" disabled={busy} onClick={edit}>
              {maintained.activeDraftId ? "继续已有草稿" : "新建修订草稿"}
            </button>
            {maintained.activeDraftId && maintained.activeDraftRevision != null && <button className="secondary"
              type="button" disabled={busy} onClick={() => show("takeover")}>接手草稿</button>}
            {source?.level >= 3 && <button className="secondary" type="button" disabled={busy}
              onClick={() => show("copy")}>复制所选版本</button>}
          </>}
          <button className="secondary" type="button" disabled={busy} onClick={changeState}>
            {maintained.state === "RETIRED" ? "恢复题目" : "停用题目"}
          </button>
        </div>
        <VersionPanel key={maintained.versionId} path={path} call={call}
          row={{ ...row, ...maintained, title: maintained.content.title }} allowAnswers onVersion={setVersion} />
      </> : !error && <p role="status">正在读取题目维护权限…</p>}
      {modal && <Dialog title={modal === "takeover" ? "接手草稿" : "复制所选版本"} close={() => { if (!busy) setModal(""); }}>
        <form className="space-dialog-form" onSubmit={submitModal}>
          <Notice error>{error}</Notice>
          {modal === "takeover" ? <>
            <label>接手理由<textarea name="reason" required maxLength={1000} rows={3} /></label>
            <label className="question-check"><input type="checkbox" name="replaceSource" />改用当前空间的题目引用作为来源</label>
          </> : <TargetFields {...{ base, call, spaces }} setUnavailable={setTargetUnavailable} />}
          <button className="primary" disabled={busy || (modal === "copy" && targetUnavailable)}>确认</button>
        </form>
      </Dialog>}
    </section>
  );
}
