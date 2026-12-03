/** 提供各题型在编辑和预览时共用的组件。 */
import React from "react";

function addItem(items) {
  return [...items, { id: crypto.randomUUID(), text: "" }];
}

function changeAt(items, index, next) {
  return items.map((item, position) => position === index ? next : item);
}

function without(items, position) {
  return items.filter((_, index) => position !== index);
}

function TextRows({ title, items, onChange }) {
  return (
    <section className="question-fields">
      <h3>{title}</h3>
      {items.map((item, index) => (
        <div className="question-line" key={item.id}>
          <label>{title} {index + 1}
            <input value={item.text || ""} maxLength={10000}
              onChange={(event) => onChange(changeAt(items, index, { ...item, text: event.target.value }))} />
          </label>
          <button type="button" className="secondary" aria-label={"删除" + title + " " + (index + 1)}
            onClick={() => onChange(without(items, index))}>删除</button>
        </div>
      ))}
      <button type="button" className="secondary" disabled={items.length >= 100} onClick={() => onChange(addItem(items))}>添加{title}</button>
    </section>
  );
}

function Choices({ type, body, solution, update }) {
  const options = body.options || [];
  const multiple = type === "MULTIPLE";
  const selected = multiple ? solution.optionIds || [] : [solution.optionId];

  function changeOptions(next) {
    const valid = new Set(next.map((item) => item.id));
    const retained = selected.filter((key) => valid.has(key));
    update({ options: next }, multiple ? { optionIds: retained } : { optionId: retained[0] || null });
  }

  function toggle(key, checked) {
    if (multiple) update({}, { optionIds: checked ? [...selected, key] : selected.filter((value) => value !== key) });
    else update({}, { optionId: key });
  }

  return (
    <>
      <TextRows title="选项" items={options} onChange={changeOptions} />
      <fieldset className="question-answers">
        <legend>{multiple ? "正确选项（可多选）" : "正确选项"}</legend>
        {options.map((item, index) => (
          <label className="question-check" key={item.id}>
            <input type={multiple ? "checkbox" : "radio"} checked={selected.includes(item.id)}
              onChange={(event) => toggle(item.id, event.target.checked)} />
            选项 {index + 1}{item.text && " · " + item.text}
          </label>
        ))}
        {!options.length && <p>添加选项后设置答案。</p>}
        {!multiple && solution.optionId && <button type="button" className="text-button" onClick={() => update({}, { optionId: null })}>清除答案</button>}
      </fieldset>
    </>
  );
}

function BooleanAnswer({ solution, update }) {
  return (
    <label>判断答案<select value={solution.value == null ? "" : String(solution.value)}
      onChange={(event) => update({}, { value: event.target.value === "" ? null : event.target.value === "true" })}>
      <option value="">未设置</option><option value="true">正确</option><option value="false">错误</option>
    </select></label>
  );
}

function Blanks({ body, solution, update }) {
  const blanks = body.blanks || [];
  const answers = solution.blanks || {};
  function remove(key) {
    const { [key]: removed, ...remaining } = answers;
    update({ blanks: blanks.filter((item) => item !== key) }, { blanks: remaining });
  }

  function change(key, answer, patch) {
    update({}, { blanks: { ...answers, [key]: { ...answer, ...patch } } });
  }

  return (
    <section className="question-fields">
      <h3>填空与答案</h3>
      <p>空位按下方顺序作答。自动评分的每个候选答案单独一行。</p>
      {blanks.map((key, index) => {
        const answer = answers[key] || { manual: false, accepted: [] };
        return (
          <section className="question-subcard" key={key}>
            <div className="question-section-heading"><h4>第 {index + 1} 空</h4>
              <button type="button" className="secondary" onClick={() => remove(key)}>删除此空</button>
            </div>
            <label className="question-check"><input type="checkbox" checked={answer.manual}
              onChange={(event) => change(key, answer, { manual: event.target.checked })} />人工评分</label>
            <label>候选答案<textarea rows={2} value={(answer.accepted || []).join("\n")}
              onChange={(event) => change(key, answer, { accepted: event.target.value.split("\n") })} /></label>
          </section>
        );
      })}
      <button type="button" className="secondary" disabled={blanks.length >= 100} onClick={() => {
        const key = crypto.randomUUID();
        update({ blanks: [...blanks, key] }, { blanks: { ...answers, [key]: { manual: false, accepted: [] } } });
      }}>添加空位</button>
    </section>
  );
}

function Ordering({ body, solution, update }) {
  const items = body.elements || [];
  const correct = solution.order || [];

  return (
    <>
      <TextRows title="排序元素" items={items} onChange={(elements) => {
        const ids = new Set(elements.map((item) => item.id));
        update({ elements }, { order: correct.filter((key) => ids.has(key)) });
      }} />
      {items.length > 0 && <section className="question-fields">
        <h3>正确顺序</h3>
        <p>按正确顺序逐项加入。清空后可重新排列。</p>
        <ol>{correct.map((key) => <li key={key}>{items.find((item) => item.id === key)?.text || "未命名元素"}</li>)}</ol>
        <div className="question-line">
          <label>加入下一项<select value="" disabled={correct.length >= items.length}
            onChange={(event) => event.target.value && update({}, { order: [...correct, event.target.value] })}>
            <option value="">选择排序元素</option>
            {items.map((item, index) => !correct.includes(item.id)
              && <option key={item.id} value={item.id}>{item.text || "元素 " + (index + 1)}</option>)}
          </select></label>
          <button type="button" className="secondary" disabled={!correct.length} onClick={() => update({}, { order: [] })}>清空顺序</button>
        </div>
      </section>}
    </>
  );
}

function Matching({ body, solution, update }) {
  const left = body.left || [];
  const right = body.right || [];
  const pairs = solution.pairs || [];

  function change(side, values) {
    const field = side + "Id";
    const ids = new Set(values.map((item) => item.id));
    update({ [side]: values }, { pairs: pairs.filter((pair) => ids.has(pair[field])) });
  }

  return (
    <>
      <div className="question-two-columns">
        <TextRows title="左侧条目" items={left} onChange={(values) => change("left", values)} />
        <TextRows title="右侧条目" items={right} onChange={(values) => change("right", values)} />
      </div>
      {left.length > 0 && <section className="question-fields">
        <h3>正确配对</h3>
        {left.map((item, index) => {
          const current = pairs.find((pair) => pair.leftId === item.id)?.rightId || "";
          return (
            <label key={item.id}>左侧 {index + 1}{item.text && " · " + item.text}
              <select value={current} onChange={(event) => {
                const remaining = pairs.filter((pair) => pair.leftId !== item.id);
                const rightId = event.target.value;
                update({}, { pairs: rightId ? [...remaining, { leftId: item.id, rightId }] : remaining });
              }}>
                <option value="">未配对</option>
                {right.map((option, position) => (current === option.id || !pairs.some((pair) => pair.rightId === option.id))
                  && <option key={option.id} value={option.id}>{option.text || "右侧 " + (position + 1)}</option>)}
              </select>
            </label>
          );
        })}
      </section>}
    </>
  );
}

export const typeFields = {
  SINGLE: Choices,
  MULTIPLE: Choices,
  BOOLEAN: BooleanAnswer,
  FILL: Blanks,
  TEXT: function TextAnswer({ solution, update }) {
    return <label>参考答案<textarea rows={3} maxLength={30000} value={solution.text || ""}
      onChange={(event) => update({}, { text: event.target.value })} /></label>;
  },
  ORDER: Ordering,
  MATCH: Matching,
};
