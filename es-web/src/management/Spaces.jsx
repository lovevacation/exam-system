import React from "react";
import { useState } from "react";
import { id, query } from "../api";
import { levels } from "./spaceLevels";
import { Editor, Selector } from "./forms";

export function Spaces({ spaces, write, busy, root, call, base, refresh, loadMore }) {
  const [spaceId, setSpaceId] = useState("");
  const item = spaces.find(({ space }) => space.id === spaceId);
  const space = item?.space;

  function save(event) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    refresh(() => call(base + "/spaces/" + id(space.id), {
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

  return (
    <div className="management-forms">
      {root && <Editor title="新建空间" busy={busy} action={(data) => write("POST", "/spaces", { name: data.get("name") })}>
        <label>空间名称<input name="name" required maxLength={200} /></label>
      </Editor>}
      <section className="platform-card">
        <h2>空间资料</h2>
        <Selector label="选择空间" items={spaces.map(({ space }) => space)} value={spaceId} onChange={setSpaceId} />
        {loadMore}
        {!space && <p>{spaces.length ? "选择空间查看资料。" : "暂无可访问的空间。"}</p>}
        {space && item.configuredLevel < 3 && (
          <p>{space.description || "暂无说明"} · {levels[item.effectiveLevel]}</p>
        )}
        {space && item.configuredLevel >= 3 && (
          <form key={space.id + ":" + space.revision} onSubmit={save}>
            <label>空间名称<input name="name" defaultValue={space.name} required maxLength={200} /></label>
            <label>说明<textarea name="description" defaultValue={space.description} rows={3} maxLength={2000} /></label>
            <label>状态<select name="status" defaultValue={space.status}>
              <option value="ACTIVE">启用</option><option value="DISABLED">停用</option>
            </select></label>
            <label className="management-checkbox"><input name="publicRead" type="checkbox" defaultChecked={space.publicRead} /> 允许公开读取</label>
            <div className="platform-actions">
              <button className="primary" disabled={busy}>保存空间</button>
              <button className="secondary" type="button" disabled={busy} onClick={() => {
                if (window.confirm("删除此空空间？")) refresh(() => call(base + "/spaces/" + id(space.id) + query({ revision: String(space.revision) }), { method: "DELETE" }));
              }}>删除空间</button>
            </div>
          </form>
        )}
      </section>
    </div>
  );
}
