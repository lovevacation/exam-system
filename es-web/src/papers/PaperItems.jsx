import React, { useState } from "react";
import { id, query } from "../api";
import { types } from "../data";
import { Notice } from "../ui";
import { paperPositions } from "./model";
import { PaperQuestion } from "./PaperQuestion";
import { QuestionPicker } from "./QuestionPicker";

function RandomFill({ call, path, paper, positions, busy, run }) {
  const [mode, setMode] = useState("EMPTY");
  const [preview, setPreview] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const labels = new Map(positions.map((position) => [position.key, "第 " + position.number + " 题"]));

  async function prepare() {
    setLoading(true);
    setError("");
    setPreview(null);
    try {
      // Java accepts a long seed. Use an exact JSON integer for browser round trips.
      const seed = crypto.getRandomValues(new Uint32Array(1))[0];
      const input = { revision: paper.revision, mode, seed };
      const check = await call(path + "/fill-preview", { method: "POST", body: input });
      setPreview({ check, input });
    } catch (failure) {
      setError(failure.message);
    } finally {
      setLoading(false);
    }
  }

  async function fill() {
    const { check, input } = preview;
    setPreview(null);
    await run(() => call(path + "/fill", {
      method: "POST", body: { ...input, expectedPoolDigest: check.poolDigest },
    }), "随机填充已保存。");
  }

  return (
    <section className="platform-card">
      <h2>随机填充</h2>
      <div className="question-line">
        <label>填充方式<select value={mode} disabled={busy || loading} onChange={(event) => {
          setMode(event.target.value);
          setPreview(null);
        }}>
          <option value="EMPTY">只补空位</option><option value="REPLACE_UNLOCKED">重填未锁定题位</option>
        </select></label>
        <button className="secondary" type="button" disabled={busy || loading || !positions.length} onClick={prepare}>预览候选</button>
      </div>
      <Notice error>{error}</Notice>
      {loading && <p role="status">正在检查候选…</p>}
      {preview && <>
        <p>待填 {preview.check.pendingCount} 题 · {preview.check.uniqueCandidates} 道不同候选题</p>
        {Object.keys(preview.check.candidateCounts).length > 0 && <details>
          <summary>各题位候选数</summary>
          <ul>{Object.entries(preview.check.candidateCounts).map(([key, count]) =>
            <li key={key}>{labels.get(key)} · {count} 道</li>)}</ul>
        </details>}
        {!preview.check.feasible && <Notice error>无法完整填充。未满足的题位为 {preview.check.unfilledPositions.map((key) => labels.get(key)).join("、")}。</Notice>}
        {preview.check.feasible && preview.check.pendingCount > 0 &&
          <button className="primary" type="button" disabled={busy} onClick={fill}>应用随机填充</button>}
      </>}
    </section>
  );
}

export function PaperItems({ org, call, path, paper, spaces, busy, error, initialise, run }) {
  const [modal, setModal] = useState(null);
  const positions = paperPositions(paper.structure);
  const byKey = new Map(paper.items.map((item) => [item.position, item]));
  const bySpace = new Map(spaces.map((space) => [space.id, space.name]));
  const editing = paper.state === "DRAFT";
  const close = () => { setModal(null); initialise(); };

  function itemPath(key) {
    return path + "/items/" + id(key);
  }

  function action(key, route, method, body, message) {
    return run(() => call(itemPath(key) + route, { method, body }), message);
  }

  return (
    <div>
      {editing && <RandomFill key={paper.revision} {...{ call, path, paper, positions, busy, run }} />}
      <section className="platform-card">
        <h2>题位</h2>
        {!positions.length && <p>保存试卷结构后即可选题。</p>}
        <ol className="space-records paper-position-list">
          {positions.map((position) => {
            const item = byKey.get(position.key);
            const selection = item?.selection;
            return (
              <li key={position.key}>
                <div>
                  <strong>第 {position.number} 题 · {item?.content?.title || (selection ? "所选来源不可用" : "待选题")}</strong>
                  <small>{position.section} · {types[position.group.type]} · {position.group.maxScore} 分
                    {selection && " · " + (bySpace.get(selection.spaceId) || "原来源") +
                      " · " + (selection.origin === "RANDOM" ? "随机" : "手工") +
                      " · " + (selection.locked ? "已锁定" : "未锁定")}</small>
                  {selection && <details><summary>计分项</summary>
                    <ul>{Object.entries(selection.gradingPoints).map(([key, points]) =>
                      <li key={key}>{key} · {points} 分</li>)}</ul>
                  </details>}
                </div>
                <div className="platform-actions">
                  {editing && <button className="secondary" type="button" disabled={busy}
                    onClick={() => { initialise(); setModal({ kind: "pick", position }); }}>{selection ? "换题" : "手工选题"}</button>}
                  {selection && editing && <>
                    <button className="text-button" type="button" disabled={busy} onClick={() =>
                      action(position.key, "/lock", "PUT", { revision: paper.revision, locked: !selection.locked }, "题位锁定状态已更新。")
                    }>{selection.locked ? "解锁" : "锁定"}</button>
                    <button className="text-button" type="button" disabled={busy} onClick={() => {
                      if (window.confirm("清空这个题位？")) action(position.key,
                        query({ revision: String(paper.revision) }), "DELETE", undefined, "题位已清空。");
                    }}>清空</button>
                  </>}
                  {item?.content && <button className="text-button" type="button" onClick={() =>
                    setModal({ kind: "working", position, content: item.content })}>查看题项</button>}
                  {selection && <button className="text-button" type="button" onClick={() =>
                    setModal({ kind: "source", position })}>查看原题</button>}
                </div>
              </li>
            );
          })}
        </ol>
      </section>
      {modal?.kind === "pick" && <QuestionPicker {...{ org, call, spaces, busy, error, close }} position={modal.position}
        selection={paper.selections[modal.position.key]}
        used={new Set(Object.entries(paper.selections).filter(([key]) => key !== modal.position.key).map(([, value]) => value.questionId))}
        save={async (source) => {
          if (await action(modal.position.key, "", "PUT", { revision: paper.revision, ...source }, "题位已保存。")) close();
        }} />}
      {modal && modal.kind !== "pick" && <PaperQuestion title={"第 " + modal.position.number + " 题"} content={modal.content}
        {...{ call, close }} endpoint={itemPath(modal.position.key)} source={modal.kind === "source"} />}
    </div>
  );
}
