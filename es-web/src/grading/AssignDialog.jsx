/** 配置阅卷分派范围、执行者和分派策略。 */
import React, { useState } from "react";
import { id } from "../api";
import { coordinateLabel } from "../exam-organizer/model";
import { Dialog, Notice, PageControls } from "../ui";
import { useCursorPage } from "../useCursorPage";

export function AssignDialog({ call, base, path, contextId, results, close, saved }) {
  const coordinates = useCursorPage(call, base + "/exams/contexts/" + id(contextId) + "/people-coordinates");
  const [scope, setScope] = useState({});
  const [people, setPeople] = useState(null);
  const [member, setMember] = useState("");
  const [reason, setReason] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const selected = Object.keys(scope).length;
  const correctionCount = results.filter((result) => result.gradingState === "FINAL").length;

  async function run(action) {
    setError("");
    setBusy(true);
    try {
      await action();
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  function choose(option, checked) {
    const updated = { ...scope };
    if (checked) updated[option.roleId] = { nodeId: option.nodeId, roleId: option.roleId };
    else delete updated[option.roleId];
    setScope(updated);
    setPeople(null);
    setMember("");
  }

  function search() {
    run(async () => {
      setMember("");
      setPeople(null);
      const response = await call(path + "/grading-candidates", {
        method: "POST", body: { selectors: Object.values(scope), resultId: results.length === 1 ? results[0].id : null },
      });
      const excluded = new Set(results.map((result) => result.ownerMemberId));
      setPeople(response.filter((person) => !excluded.has(person.memberId)));
    });
  }

  function assign(event) {
    event.preventDefault();
    run(async () => {
      await call(path + "/grading-assignments", {
        method: "POST",
        body: { assignments: results.map((result) => ({
          resultId: result.id, resultRevision: result.revision, assignmentRevision: result.assignmentRevision,
          graderMemberId: member, kind: result.gradingState === "FINAL" ? "CORRECTION" : "GRADE", reason: reason.trim(),
        })) },
      });
      saved(`已分派 ${results.length} 份答卷。`);
    });
  }

  return <Dialog title="分派阅卷或纠错" close={() => { if (!busy) close(); }}>
    <form className="dialog-content question-fields" onSubmit={assign}>
      <Notice error>{error}</Notice>
      <p>{results.length - correctionCount} 份阅卷 · {correctionCount} 份纠错</p>
      {results.some((result) => result.activeTaskId) && <p>已分派的答卷会换给新阅卷人，原任务将关闭。</p>}
      <fieldset className="question-form-reset question-fields" disabled={busy}>
        <legend>筛选阅卷人身份（已选 {selected} / 100）</legend>
        <ul className="space-records">{coordinates.rows.map((option) => <li key={option.roleId}>
          <label className="exam-coordinate"><input type="checkbox" checked={Boolean(scope[option.roleId])}
            disabled={selected >= 100 && !scope[option.roleId]} onChange={(event) => choose(option, event.target.checked)} />
            {coordinateLabel(option)}</label>
        </li>)}</ul>
        <div className="platform-actions">
          <PageControls page={coordinates} label="阅卷身份" />
          <button className="secondary" type="button" disabled={!selected} onClick={search}>查询有资格的阅卷人</button>
        </div>
        {people && (people.length ? <label>阅卷人<select required value={member} onChange={(event) => setMember(event.target.value)}>
          <option value="">请选择</option>
          {people.map((person) => <option value={person.memberId} key={person.memberId}>{person.name}</option>)}
        </select></label> : <Notice>没有可批改这些答卷的候选人。</Notice>)}
        <label>分派理由{correctionCount > 0 && "（纠错必填）"}<textarea value={reason} maxLength={2000}
          required={correctionCount > 0} onChange={(event) => setReason(event.target.value)} /></label>
      </fieldset>
      <button className="primary" disabled={busy || !member || (!!correctionCount && !reason.trim())}>确认分派</button>
    </form>
  </Dialog>;
}
