/** 封装成绩发布、纠错和阅卷状态操作。 */
import React, { useState } from "react";
import { Dialog, Notice, PageControls } from "../ui";
import { useCursorPage } from "../useCursorPage";
import { useResource } from "../useResource";

const modes = { HIDDEN: "暂不开放", SCORE: "仅成绩", DETAILS: "成绩与本人作答详情" };

export function ResultPolicy({ call, path }) {
  const resource = useResource(call, path + "/result-policy");
  const [saved, setSaved] = useState(null);
  const [mode, setMode] = useState("");
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [busy, setBusy] = useState(false);
  const current = saved || resource.data;

  async function save(event) {
    event.preventDefault();
    setBusy(true);
    setError("");
    setNotice("");
    try {
      setSaved(await call(path + "/result-policy", { method: "PUT", body: { revision: current.revision, mode } }));
      setMode("");
      setNotice("已保存成绩开放策略。");
    } catch (failure) {
      setError(failure.message);
      if (failure.status === 409) {
        setSaved(null);
        setMode("");
        resource.retry();
      }
    } finally {
      setBusy(false);
    }
  }

  return <form className="question-subcard question-fields" onSubmit={save}>
    <h3>本人成绩开放</h3>
    <Notice error>{error || resource.error}</Notice><Notice>{notice}</Notice>
    {resource.loading && <p role="status">正在读取开放策略…</p>}
    {current && <div className="question-line">
      <label>访问档位<select value={mode || current.mode} onChange={(event) => setMode(event.target.value)} disabled={busy}>
        {Object.entries(modes).map(([value, label]) => <option value={value} key={value}>{label}</option>)}
      </select></label>
      <button className="secondary" disabled={busy || !mode || mode === current.mode}>保存开放策略</button>
    </div>}
  </form>;
}

export function ArchiveDialog({ call, base, path, revision, archived, close }) {
  const page = useCursorPage(call, base + "/spaces");
  const [space, setSpace] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const destinations = page.rows.filter((item) =>
    item.effectiveLevel >= 2 && item.space.status === "ACTIVE" && !item.space.publicRead);

  async function archive(event) {
    event.preventDefault();
    if (!window.confirm("将本场成绩和答卷的访问交接至所选私有空间。确定归档？")) return;
    setBusy(true);
    setError("");
    try {
      await call(path + "/archive", { method: "POST", body: { revision, spaceId: space } });
      archived("考试已归档。可从目标空间查看归档资源。");
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  return <Dialog title="归档正式考试" close={() => { if (!busy) close(); }}>
    <form className="dialog-content question-fields" onSubmit={archive}>
      <Notice error>{error}</Notice>
      <p>请选择具有维护权限的私有空间。考试结束且阅卷、纠错均已完成后方可归档。</p>
      <label>目标私有空间<select required value={space} disabled={busy} onChange={(event) => setSpace(event.target.value)}>
        <option value="">请选择</option>
        {destinations.map(({ space: row }) => <option value={row.id} key={row.id}>{row.name}</option>)}
      </select></label>
      <PageControls page={page} label="空间" />
      {!destinations.length && !page.next && !page.busy && !page.error && <Notice>没有可用的目标空间。</Notice>}
      <button className="primary" disabled={busy || !space}>确认归档</button>
    </form>
  </Dialog>;
}
