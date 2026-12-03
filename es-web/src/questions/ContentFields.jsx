/** 按题型渲染题面和答案编辑字段。 */
import React, { useState } from "react";
import { difficulty, types } from "../data";
import { AttachmentFields } from "./Attachments";
import { emptyQuestion } from "./content";
import { typeFields } from "./Types";

export function ContentFields({ content, change, attachments, child = false }) {
  const [newChildType, setNewChildType] = useState("SINGLE");
  const body = content.body || {};
  const solution = content.solution || {};
  const type = content.type;
  const Fields = typeFields[type];
  const children = body.children || [];

  function update(bodyPatch, solutionPatch) {
    change({ ...content, body: { ...body, ...bodyPatch }, solution: { ...solution, ...solutionPatch } });
  }

  function field(name, value) {
    change({ ...content, [name]: value });
  }

  function replaceChild(key, next) {
    update({ children: children.map((entry) => entry.id === key ? { ...entry, content: next } : entry) }, {});
  }

  return (
    <div className="question-fields">
      <div className="question-two-columns">
        <label>{child ? "子题标题" : "题目标题"}
          <input value={content.title || ""} maxLength={200} onChange={(event) => field("title", event.target.value)} />
        </label>
        <label>难度<select value={content.difficulty || ""} onChange={(event) => field("difficulty", event.target.value || null)}>
          <option value="">未设置</option>
          {Object.entries(difficulty).map(([key, text]) => <option value={key} key={key}>{text}</option>)}
        </select></label>
      </div>
      {!child && <label>标签（每行一个）<textarea rows={2} value={(content.tags || []).join("\n")}
        onChange={(event) => field("tags", event.target.value.split("\n"))} /></label>}
      <label>{type === "COMPOSITE" ? "公共题干" : "题干"}<textarea rows={4} maxLength={30000} value={body.text || ""}
        onChange={(event) => update({ text: event.target.value }, {})} /></label>
      {attachments && <AttachmentFields purpose="BODY" values={body.attachments || []}
        change={(values) => update({ attachments: values }, {})} {...attachments} />}
      {Fields && <Fields {...{ type, body, solution, update }} />}
      <label>解析<textarea rows={3} maxLength={30000} value={content.analysis || ""}
        onChange={(event) => field("analysis", event.target.value)} /></label>
      {attachments && <AttachmentFields purpose="ANSWER" values={solution.attachments || []}
        change={(values) => update({}, { attachments: values })} {...attachments} />}
      {type === "COMPOSITE" && (
        <section className="question-fields">
          <h3>子题</h3>
          {children.map((entry, index) => (
            <fieldset className="question-subcard" key={entry.id}>
              <legend>子题 {index + 1} · {types[entry.content.type]}</legend>
              <div className="question-section-heading">
                <button type="button" className="secondary" onClick={() => {
                  if (window.confirm("移除此子题及其作答配置？")) {
                    update({ children: children.filter((item) => item.id !== entry.id) }, {});
                  }
                }}>移除子题</button>
              </div>
              <ContentFields child content={entry.content} change={(next) => replaceChild(entry.id, next)} attachments={attachments} />
            </fieldset>
          ))}
          <div className="question-line">
            <label>子题类型<select value={newChildType} onChange={(event) => setNewChildType(event.target.value)}>
              {Object.entries(types).filter(([key]) => key !== "COMPOSITE").map(([key, text]) =>
                <option key={key} value={key}>{text}</option>)}
            </select></label>
            <button type="button" className="secondary" disabled={children.length >= 50} onClick={() =>
              update({ children: [...children, { id: crypto.randomUUID(), content: emptyQuestion(newChildType) }] }, {})
            }>添加子题</button>
          </div>
        </section>
      )}
    </div>
  );
}
