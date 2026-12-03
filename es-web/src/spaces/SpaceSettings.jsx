/** 编辑空间的基本设置与可用状态。 */
import React from "react";
import { id, query } from "../api";

export function SpaceSettings({ space, busy, call, base, refresh }) {
  const path = base + "/spaces/" + id(space.id);

  function save(event) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    refresh(() => call(path, {
      method: "PUT",
      body: {
        revision: space.revision,
        name: data.get("name"),
        description: data.get("description"),
        status: data.get("status"),
        publicRead: data.has("publicRead"),
      },
    }));
  }

  function remove() {
    if (!window.confirm("删除此空空间？")) return;
    refresh(() => call(path + query({ revision: String(space.revision) }), { method: "DELETE" }));
  }

  return (
    <form key={space.id + ":" + space.revision} onSubmit={save}>
      <label>空间名称<input name="name" defaultValue={space.name} required maxLength={200} /></label>
      <label>说明<textarea name="description" defaultValue={space.description} rows={3} maxLength={2000} /></label>
      <label>状态<select name="status" defaultValue={space.status}>
        <option value="ACTIVE">启用</option><option value="DISABLED">停用</option>
      </select></label>
      <label className="management-checkbox"><input name="publicRead" type="checkbox" defaultChecked={space.publicRead} /> 允许登录用户对外读取</label>
      <div className="platform-actions">
        <button className="primary" disabled={busy}>保存空间</button>
        <button className="secondary" type="button" disabled={busy} onClick={remove}>删除空间</button>
      </div>
    </form>
  );
}
