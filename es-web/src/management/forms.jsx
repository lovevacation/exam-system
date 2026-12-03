/** 复用机构管理表单的提交、禁用和错误展示。 */
import React from "react";

export function Selector({ name, label, items, text = (item) => item.name, value, optional = false, onChange }) {
  return (
    <label>
      {label}
      <select
        name={name}
        required={!optional}
        {...(value === undefined ? {} : { value })}
        onChange={onChange && ((event) => onChange(event.target.value))}
      >
        <option value="">{optional ? "无" : "请选择"}</option>
        {items.map((item) => <option key={item.id} value={item.id}>{text(item)}</option>)}
      </select>
    </label>
  );
}

export function Editor({ title, busy, disabled, action, children, label = "保存" }) {
  return (
    <form className="platform-card" onSubmit={(event) => {
      event.preventDefault();
      action(new FormData(event.currentTarget));
    }}>
      <h2>{title}</h2>
      <fieldset disabled={busy || disabled}>{children}</fieldset>
      <button className="primary" disabled={busy || disabled}>{label}</button>
    </form>
  );
}
