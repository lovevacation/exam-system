/** 维护整卷分区、组和小题结构。 */
import React, { useState } from "react";
import { id } from "../api";
import { difficulty, types } from "../data";
import { pathName } from "../management/scope";
import { useDirectoryChoices } from "../spaces/useDirectoryChoices";
import { Notice } from "../ui";
import { editableLayout, moveItem, paperEnvelope, structureId } from "./model";

function Reorder({ index, length, move, remove, name }) {
  return (
    <div className="platform-actions">
      <button className="text-button" type="button" aria-label={"上移" + name} disabled={index === 0} onClick={() => move(-1)}>上移</button>
      <button className="text-button" type="button" aria-label={"下移" + name} disabled={index === length - 1} onClick={() => move(1)}>下移</button>
      <button className="text-button" type="button" aria-label={"删除" + name} onClick={remove}>删除</button>
    </div>
  );
}

function SourceFields({ source, spaces, call, base, change, remove, index }) {
  const choices = useDirectoryChoices(call, base + "/spaces/" + id(source.spaceId) + "/directories", Boolean(source.spaceId));
  const nodes = new Map(choices.items.map((item) => [item.id, item]));
  return (
    <div className="paper-source-row">
      <label>来源空间 {index + 1}<select required value={source.spaceId}
        onChange={(event) => change({ ...source, spaceId: event.target.value, directoryId: null })}>
        <option value="">请选择</option>
        {source.spaceId && !spaces.some((space) => space.id === source.spaceId)
          && <option value={source.spaceId}>当前来源不可访问</option>}
        {spaces.map((space) => <option key={space.id} value={space.id}>{space.name}</option>)}
      </select></label>
      <label>来源目录 {index + 1}<select value={source.directoryId || ""} disabled={!source.spaceId || choices.loading}
        onChange={(event) => change({ ...source, directoryId: event.target.value || null })}>
        <option value="">整个空间</option>
        {source.directoryId && !nodes.has(source.directoryId) && <option value={source.directoryId}>当前目录</option>}
        {choices.items.map((item) => <option key={item.id} value={item.id}>{pathName(item, nodes)}</option>)}
      </select></label>
      <label>权重 {index + 1}<input type="number" min="0" max="1000000" step="0.0001"
        value={source.weight ?? "1"} onChange={(event) => change({ ...source, weight: event.target.value })} /></label>
      <button className="text-button" type="button" onClick={remove}>删除来源</button>
      <Notice error>{choices.error}</Notice>
    </div>
  );
}

function Sources({ value, change, ...props }) {
  return (
    <div className="question-fields">
      {value.map((source, index) => <SourceFields key={source.clientId} {...props} {...{ source, index }}
        change={(next) => change(value.map((item) => item.clientId === source.clientId ? next : item))}
        remove={() => change(value.filter((item) => item.clientId !== source.clientId))} />)}
      <button className="secondary" type="button" disabled={value.length >= 20} onClick={() =>
        change([...value, { clientId: structureId(), spaceId: "", directoryId: null, weight: "1" }])
      }>添加来源</button>
    </div>
  );
}

function ScoreFields({ group, sample, change }) {
  function append(key = "", score = "") {
    return { id: structureId(), key, score };
  }
  return (
    <details className="paper-sources">
      <summary>细项分值</summary>
      <p>留空时按计分项均分。自定义时，计分键须与每道选题一致，且分值合计等于每题满分。</p>
      {group.scoring.map((entry, index) => (
        <div className="question-line" key={entry.id}>
          <label>计分键 {index + 1}<input maxLength={200} required value={entry.key} onChange={(event) =>
            change(group.scoring.map((item) => item.id === entry.id ? { ...item, key: event.target.value } : item))} /></label>
          <label>细项分值 {index + 1}<input type="number" min="0" step="0.01" required value={entry.score} onChange={(event) =>
            change(group.scoring.map((item) => item.id === entry.id ? { ...item, score: event.target.value } : item))} /></label>
          <button className="text-button" type="button" onClick={() => change(group.scoring.filter((item) => item.id !== entry.id))}>删除细项</button>
        </div>
      ))}
      <div className="platform-actions">
        <button className="secondary" type="button" onClick={() => change([...group.scoring, append()])}>添加计分项</button>
        {sample && !group.scoring.length && <button className="secondary" type="button" onClick={() =>
          change(Object.entries(sample).map(([key, score]) => append(key, score)))
        }>从已选题导入计分项</button>}
      </div>
    </details>
  );
}

function GroupFields({ group, index, length, setGroup, move, remove, sample, scope }) {
  return (
    <fieldset className="question-subcard paper-group">
      <legend>题组 {index + 1}</legend>
      <Reorder {...{ index, length, move, remove }} name={"题组 " + (index + 1)} />
      <div className="question-two-columns">
        <label>题组题型<select value={group.type} onChange={(event) => setGroup({ ...group, type: event.target.value })}>
          {Object.entries(types).map(([value, text]) => <option key={value} value={value}>{text}</option>)}
        </select></label>
        <label>题量<input type="number" min="1" max="200" required value={group.count} onChange={(event) =>
          setGroup({ ...group, count: event.target.value })} /></label>
        <label>每题满分<input type="number" min="0" step="0.01" required value={group.maxScore} onChange={(event) =>
          setGroup({ ...group, maxScore: event.target.value })} /></label>
        <label>难度限制<select value={group.difficulty || ""} onChange={(event) =>
          setGroup({ ...group, difficulty: event.target.value })}>
          <option value="">不限</option>
          {Object.entries(difficulty).map(([value, text]) => <option key={value} value={value}>{text}</option>)}
        </select></label>
      </div>
      <label>必含标签（每行一个）<textarea rows={2} value={group.tags} onChange={(event) =>
        setGroup({ ...group, tags: event.target.value })} /></label>
      <ScoreFields group={group} sample={sample} change={(scoring) => setGroup({ ...group, scoring })} />
      <details className="paper-sources">
        <summary>题组随机来源</summary>
        <label>来源模式<select value={group.sources === null ? "inherit" : "own"} onChange={(event) =>
          setGroup({ ...group, sources: event.target.value === "inherit" ? null : [] })}>
          <option value="inherit">继承全卷来源</option><option value="own">自定义来源</option>
        </select></label>
        {group.sources !== null && <>
          {!group.sources.length && <p>自定义来源为空时，本组只能手工选题。</p>}
          <Sources value={group.sources} change={(sources) => setGroup({ ...group, sources })} {...scope} />
        </>}
      </details>
    </fieldset>
  );
}

export function PaperStructure({ paper, busy, changed, save, scope }) {
  const [title, setTitle] = useState(paper.title);
  const [layout, setLayout] = useState(() => editableLayout(paper.structure));
  const [clear, setClear] = useState(false);
  const [error, setError] = useState("");

  function update(patch) {
    changed(true);
    setLayout((current) => ({ ...current, ...patch }));
  }

  function replaceSection(section, next) {
    update({ sections: layout.sections.map((item) => item.id === section.id ? next : item) });
  }

  function submit(event) {
    event.preventDefault();
    setError("");
    try {
      save({ ...paperEnvelope(title, layout), clearAffected: clear });
    } catch (failure) {
      setError(failure.message);
    }
  }

  return (
    <form className="platform-card paper-layout" onSubmit={submit}>
      <h2>试卷结构</h2>
      <fieldset className="question-form-reset" disabled={busy}>
        <label>试卷名称<input required maxLength={200} value={title} onChange={(event) => {
          changed(true);
          setTitle(event.target.value);
        }} /></label>
        <details className="paper-sources" open>
          <summary>全卷随机来源</summary>
          <p>来源权重影响抽取偏好。权重为 0 的来源不参加随机选题。</p>
          <Sources value={layout.sources} change={(sources) => update({ sources })} {...scope} />
        </details>
        {layout.sections.map((section, index) => (
          <section className="question-subcard paper-section" key={section.id}>
            <div className="question-section-heading">
              <h3>章节 {index + 1}</h3>
              <Reorder name={"章节 " + (index + 1)} index={index} length={layout.sections.length}
                move={(direction) => update({ sections: moveItem(layout.sections, index, direction) })}
                remove={() => update({ sections: layout.sections.filter((item) => item.id !== section.id) })} />
            </div>
            <label>章节名称<input required maxLength={200} value={section.title}
              onChange={(event) => replaceSection(section, { ...section, title: event.target.value })} /></label>
            {section.groups.map((group, position) => <GroupFields key={group.id}
              {...{ group, scope }} index={position} length={section.groups.length}
              sample={Object.entries(paper.selections).find(([key]) => key.startsWith(group.id + ":"))?.[1]?.gradingPoints}
              setGroup={(next) => replaceSection(section, { ...section, groups: section.groups.map((item) => item.id === group.id ? next : item) })}
              move={(direction) => replaceSection(section, { ...section, groups: moveItem(section.groups, position, direction) })}
              remove={() => replaceSection(section, { ...section, groups: section.groups.filter((item) => item.id !== group.id) })} />)}
            <button className="secondary" type="button" disabled={section.groups.length >= 200} onClick={() =>
              replaceSection(section, { ...section, groups: [...section.groups, {
                id: structureId(), type: "SINGLE", count: "1", maxScore: "1.00",
                difficulty: null, tags: "", sources: null, scoring: [],
              }] })
            }>添加题组</button>
          </section>
        ))}
        <div className="platform-actions">
          <button className="secondary" type="button" disabled={layout.sections.length >= 20} onClick={() =>
            update({ sections: [...layout.sections, { id: structureId(), title: "", groups: [] }] })
          }>添加章节</button>
          <button className="primary" type="submit">保存结构</button>
        </div>
        <label className="management-checkbox"><input type="checkbox" checked={clear}
          onChange={(event) => setClear(event.target.checked)} />允许清除受本次结构变更影响的已选题</label>
      </fieldset>
      <Notice error>{error}</Notice>
    </form>
  );
}
