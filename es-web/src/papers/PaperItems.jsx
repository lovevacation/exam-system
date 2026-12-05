/** 维护题槽内的选题、分值和抽题条件。 */
import React, { useState } from "react";
import { id, query } from "../api";
import { types } from "../data";
import { Hierarchy } from "../components/Hierarchy";
import { Notice, QuestionBody } from "../ui";
import { paperPositions } from "./model";
import { PaperQuestion } from "./PaperQuestion";
import { QuestionStrategyPicker, useQuestionStrategies } from "../useQuestionStrategies";
import { QuestionPicker } from "./QuestionPicker";

function RandomFill({ org, call, path, paper, positions, busy, run }) {
  const [mode, setMode] = useState("EMPTY");
  const [preview, setPreview] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const strategies = useQuestionStrategies(call, org.id, "paper");
  const labels = new Map(positions.map((position) => [position.key, "第 " + position.number + " 题"]));

  async function prepare() {
    setLoading(true);
    setError("");
    setPreview(null);
    try {
      // Java accepts a long seed. Use an exact JSON integer for browser round trips.
      const seed = crypto.getRandomValues(new Uint32Array(1))[0];
      const input = { revision: paper.revision, mode, seed, selectionStrategy: strategies.selected };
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
        <QuestionStrategyPicker strategies={strategies} disabled={busy || loading} onChange={() => setPreview(null)} />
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

function PaperOutline({ sections, positions, byKey, selections, selected, onSelect }) {
  function status(list) {
    const filled = list.filter((position) => selections[position.key]);
    const locked = filled.filter((position) => selections[position.key].locked).length;
    return `已填 ${filled.length} / ${list.length} · 锁定 ${locked}`;
  }
  const nodes = sections.flatMap((section) => {
    const sectionId = "section:" + section.id;
    const sectionPositions = positions.filter((position) => position.sectionId === section.id);
    return [
      { id: sectionId, label: section.title, detail: status(sectionPositions), selectable: false },
      ...section.groups.flatMap((group, index) => {
        const groupId = "group:" + group.id;
        const groupPositions = sectionPositions.filter((position) => position.group.id === group.id);
        return [
          { id: groupId, parentId: sectionId, label: `题组 ${index + 1} · ${types[group.type]} · 每题 ${group.maxScore} 分`,
            detail: status(groupPositions), selectable: false },
          ...groupPositions.map((position) => {
            const selection = selections[position.key];
            const item = byKey.get(position.key);
            const detail = !selection ? "待选题" : [
              item?.content ? "已填" : "来源不可用", selection.locked && "已锁定",
            ].filter(Boolean).join(" · ");
            return { id: position.key, parentId: groupId,
              label: `第 ${position.number} 题${item?.content ? " · " + item.content.title : ""}`, detail };
          }),
        ];
      }),
    ];
  });
  return <Hierarchy {...{ nodes, selected, onSelect }} label="章节、题组与题位" openDepth={2} />;
}

export function PaperItems({ org, call, path, paper, spaces, busy, error, initialise, run }) {
  const [modal, setModal] = useState(null);
  const [positionKey, setPositionKey] = useState("");
  const positions = paperPositions(paper.structure);
  const byKey = new Map(paper.items.map((item) => [item.position, item]));
  const bySpace = new Map(spaces.map((space) => [space.id, space.name]));
  const editing = paper.state === "DRAFT";
  const position = positions.find((entry) => entry.key === positionKey) || positions[0];
  const item = byKey.get(position?.key);
  const selection = position && paper.selections[position.key];
  const close = () => { setModal(null); initialise(); };

  function itemPath(key) {
    return path + "/items/" + id(key);
  }

  function action(key, route, method, body, message) {
    return run(() => call(itemPath(key) + route, { method, body }), message);
  }

  return (
    <div>
      {editing && <RandomFill key={paper.revision} {...{ org, call, path, paper, positions, busy, run }} />}
      <div className="hierarchy-workspace">
        <section className="platform-card hierarchy-panel">
          <h2>试卷大纲</h2>
          {!positions.length ? <p>保存试卷结构后即可选题。</p> :
            <PaperOutline sections={paper.structure.sections} {...{ positions, byKey }}
              selections={paper.selections} selected={position.key} onSelect={setPositionKey} />}
        </section>
        {position && <section className="platform-card question-fields">
          <h2>第 {position.number} 题 · {item?.content?.title || (selection ? "所选来源不可用" : "待选题")}</h2>
          <p>{position.section} · {types[position.group.type]} · {position.group.maxScore} 分
            {selection && " · " + (bySpace.get(selection.spaceId) || "原来源") +
              " · " + (selection.origin === "RANDOM" ? "随机" : "手工") +
              " · " + (selection.locked ? "已锁定" : "未锁定")}</p>
          {item?.content && <QuestionBody content={item.content} />}
          {selection && <details><summary>计分项</summary>
            <ul>{Object.entries(selection.gradingPoints).map(([key, points]) =>
              <li key={key}>{key} · {points} 分</li>)}</ul>
          </details>}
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
        </section>}
      </div>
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
