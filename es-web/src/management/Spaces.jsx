/** 管理机构空间及角色访问档位。 */
import React from "react";
import { useState } from "react";
import { SpaceSettings } from "../spaces/SpaceSettings";
import { levels } from "./spaceLevels";
import { Editor, Selector } from "./forms";

export function Spaces({ spaces, write, busy, root, call, base, refresh, loadMore }) {
  const [spaceId, setSpaceId] = useState("");
  const item = spaces.find(({ space }) => space.id === spaceId);
  const space = item?.space;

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
          <SpaceSettings {...{ space, busy, call, base, refresh }} />
        )}
      </section>
    </div>
  );
}
