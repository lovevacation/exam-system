/** 在可访问题库中查找并选择题目。 */
import React, { useEffect, useState } from "react";
import { id, query } from "../api";
import { types } from "../data";
import { Dialog, Notice, questionPath } from "../ui";
import { VersionPanel } from "../questions/VersionPanel";

export function QuestionPicker({ org, call, spaces, position, selection, busy, error, save, close, used }) {
  const [space, setSpace] = useState(selection?.spaceId || spaces[0]?.id || "");
  const [search, setSearch] = useState("");
  const [term, setTerm] = useState("");
  const [cursor, setCursor] = useState("");
  const [page, setPage] = useState(null);
  const [current, select] = useState(null);
  const [versionId, setVersion] = useState("");
  const [locked, setLocked] = useState(selection?.locked ?? true);
  const [failure, setFailure] = useState("");
  const spaceId = spaces.some((item) => item.id === space) ? space : spaces[0]?.id;

  useEffect(() => {
    if (!spaceId) return;
    const controller = new AbortController();
    const path = "/organizations/" + id(org.id) + "/spaces/" + id(spaceId) + "/questions";
    setPage(null);
    setFailure("");
    call(path + query({ q: term, after: cursor, state: "ACTIVE", limit: 15 }), { signal: controller.signal })
      .then((result) => { if (!controller.signal.aborted) setPage(result); })
      .catch((e) => { if (!controller.signal.aborted) setFailure(e.message); });
    return () => controller.abort();
  }, [org.id, spaceId, term, cursor, call]);

  function selectSpace(value) {
    setSpace(value);
    setCursor("");
    select(null);
  }

  return (
    <Dialog title={"选题 · 第 " + position.number + " 题"} close={close}>
      <div className="space-dialog-form">
        <p>{types[position.group.type]} · 每题 {position.group.maxScore} 分</p>
        <Notice error>{error || failure}</Notice>
        {!spaces.length ? <Notice>当前没有可读空间。</Notice> : <>
          <label>来源空间<select value={spaceId} disabled={busy} onChange={(event) => selectSpace(event.target.value)}>
            {spaces.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
          </select></label>
          <form className="question-line" onSubmit={(event) => {
            event.preventDefault();
            setCursor("");
            select(null);
            setTerm(search.trim());
          }}>
            <label>搜索题目<input value={search} maxLength={200} onChange={(event) => setSearch(event.target.value)} /></label>
            <button className="secondary" disabled={busy}>搜索</button>
          </form>
          {!page && !failure && <p role="status">正在读取题库…</p>}
          {page && <>
            {page.items.length === 0 && <p>此页没有符合搜索条件的题目。</p>}
            <ul className="space-records">
              {page.items.map((row) => (
                <li key={row.questionId}>
                  <div><strong>{row.title}</strong><small>{types[row.type]} · 当前 v{row.versionNo}</small></div>
                  {used.has(row.questionId) ? <small>已在其他题位使用</small> :
                    <button className="text-button" type="button" disabled={busy} onClick={() => {
                      select(row);
                      setVersion(row.versionId);
                    }}>选择版本</button>}
                </li>
              ))}
            </ul>
            {(cursor || page.nextCursor) && <div className="platform-actions">
              <button className="secondary" type="button" disabled={!cursor || busy} onClick={() => setCursor("")}>返回首页</button>
              <button className="secondary" type="button" disabled={!page.nextCursor || busy} onClick={() => setCursor(page.nextCursor)}>下一页题目</button>
            </div>}
          </>}
          {current && <>
            <VersionPanel key={current.refId} path={questionPath(org.id, current)} {...{ call }} row={current} onVersion={setVersion} />
            <label className="question-check"><input type="checkbox" checked={locked}
              onChange={(event) => setLocked(event.target.checked)} />锁定题位，随机重填时保留</label>
            <button className="primary" type="button" disabled={busy} onClick={() =>
              save({ spaceId: current.spaceId, refId: current.refId, versionId, locked })
            }>使用所选版本</button>
          </>}
        </>}
      </div>
    </Dialog>
  );
}
