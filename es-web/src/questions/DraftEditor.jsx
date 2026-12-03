/** 编辑草稿并完成存储、校验和发布。 */
import React, { useEffect, useState } from "react";
import { Save, Send } from "lucide-react";
import { id, query } from "../api";
import { types } from "../data";
import { Dialog, Notice } from "../ui";
import { ImagePreview } from "./Attachments";
import { ContentFields } from "./ContentFields";
import { forSave } from "./content";
import { TargetFields, targetValues } from "./TargetFields";

export function DraftEditor({ initial, base, call, spaces, close, completed, reportUnsaved }) {
  const [draft, setDraft] = useState(initial);
  const [content, setContent] = useState(initial.content);
  const [dirty, setDirty] = useState(false);
  const [files, setFiles] = useState([]);
  const [targetDialog, setTargetDialog] = useState(false);
  const [targetUnavailable, setTargetUnavailable] = useState(false);
  const [preview, setPreview] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [conflict, setConflict] = useState(false);
  const [notice, setNotice] = useState("");
  const path = base + "/question-drafts/" + id(draft.id);
  const attachmentPath = path + "/attachments";

  useEffect(() => {
    const controller = new AbortController();
    call(attachmentPath, { signal: controller.signal })
      .then((items) => {
        if (!controller.signal.aborted) {
          setFiles((current) => [
            ...items, ...current.filter((item) => !items.some((stored) => stored.id === item.id && stored.purpose === item.purpose)),
          ]);
        }
      })
      .catch((failure) => { if (!controller.signal.aborted) setError(failure.message); });
    return () => controller.abort();
  }, [attachmentPath, call]);

  useEffect(() => {
    reportUnsaved(dirty || busy);
    return () => reportUnsaved(false);
  }, [busy, dirty, reportUnsaved]);

  function change(next) {
    setContent(next);
    setDirty(true);
    setNotice("");
  }

  async function run(operation) {
    setBusy(true);
    setError("");
    setNotice("");
    try {
      await operation();
    } catch (failure) {
      setConflict(failure.status === 409);
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  async function persist() {
    if (!dirty) return draft;
    const stored = await call(path, {
      method: "PUT", body: { revision: draft.revision, content: forSave(content) },
    });
    setDraft(stored);
    setDirty(false);
    setConflict(false);
    return stored;
  }

  function save() {
    run(async () => {
      await persist();
      setNotice("草稿已保存。");
    });
  }

  function publish() {
    run(async () => {
      const saved = await persist();
      const version = await call(path + "/complete", { method: "POST", body: { revision: saved.revision } });
      completed(saved, version);
    });
  }

  function reload() {
    if (dirty && !window.confirm("重新读取会放弃尚未保存的修改。继续吗？")) return;
    run(async () => {
      const current = await call(path);
      if (current.state !== "ACTIVE" || !current.content) {
        setNotice("草稿已经结束，请返回草稿列表。");
        return;
      }
      const attachments = await call(attachmentPath);
      setDraft(current);
      setContent(current.content);
      setFiles(attachments);
      setConflict(false);
      setDirty(false);
    });
  }

  function upload(purpose, file, assign) {
    run(async () => {
      const form = new FormData();
      form.set("revision", String(draft.revision));
      form.set("purpose", purpose);
      form.set("file", file);
      const meta = await call(attachmentPath, { method: "POST", body: form });
      setFiles((items) => [...items, { ...meta, purpose }]);
      assign(meta.id);
    });
  }

  function discard() {
    if (!window.confirm("放弃这个草稿？已发布的版本会保留。")) return;
    run(async () => {
      await call(path + query({ revision: String(draft.revision) }), { method: "DELETE" });
      close();
    });
  }

  function retarget(event) {
    event.preventDefault();
    const target = targetValues(new FormData(event.currentTarget));
    run(async () => {
      const changed = await call(path + "/target", { method: "PUT", body: { revision: draft.revision, ...target } });
      setDraft(changed);
      setTargetDialog(false);
      setNotice("存放位置已更新。");
    });
  }

  const targetName = spaces.find((space) => space.id === draft.targetSpaceId)?.name;
  return (
    <section className="platform-card question-editor">
      <div className="question-section-heading">
        <div>
          <h2>{draft.baseVersionId ? "修订草稿" : "新题草稿"} · {types[content.type]}</h2>
          <p>{targetName || "当前目标空间"} · {dirty ? "有未保存修改" : "草稿已同步"}</p>
        </div>
        <div className="platform-actions">
          {!draft.baseVersionId && <button className="secondary" type="button" disabled={busy} onClick={() => {
            setError("");
            setTargetDialog(true);
          }}>更改存放位置</button>}
          <button className="secondary" type="button" disabled={busy} onClick={() => {
            if (!dirty || window.confirm("放弃尚未保存的修改并返回？")) close();
          }}>返回列表</button>
        </div>
      </div>
      <fieldset className="question-form-reset" disabled={busy}>
        <ContentFields {...{ content, change }} attachments={{
          files, upload, preview: (file, url) => setPreview({ file, url }), path: attachmentPath,
          call, showError: setError,
        }} />
      </fieldset>
      <div className="question-editor-actions">
        <Notice error>{error}</Notice>
        <Notice>{notice}</Notice>
        <div className="platform-actions">
          <button className="secondary" type="button" onClick={save} disabled={busy || !dirty}><Save size={16} /> 保存草稿</button>
          <button className="primary" type="button" onClick={publish} disabled={busy}><Send size={16} /> 完成并发布</button>
          {conflict && <button className="secondary" type="button" onClick={reload} disabled={busy}>重新读取草稿</button>}
          <button className="text-button" type="button" onClick={discard} disabled={busy}>放弃此草稿</button>
        </div>
      </div>
      {preview && <ImagePreview {...preview} call={call} close={() => setPreview(null)} />}
      {targetDialog && <Dialog title="更改存放位置" close={() => { if (!busy) setTargetDialog(false); }}>
        <form className="space-dialog-form" onSubmit={retarget}>
          <Notice error>{error}</Notice>
          <TargetFields {...{ base, call, spaces }} initialSpace={draft.targetSpaceId}
            initialDirectory={draft.targetDirectoryId} setUnavailable={setTargetUnavailable} />
          <button className="primary" disabled={busy || targetUnavailable}>更新位置</button>
        </form>
      </Dialog>}
    </section>
  );
}
