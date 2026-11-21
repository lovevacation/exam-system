import React from "react";
import { useState } from "react";
import { id } from "../api";
import { within } from "./scope";
import { Editor, Selector } from "./forms";

export function Levels({ view, nodes, nodeText, nodeIndex, context, write, busy }) {
  const [targetId, setTargetId] = useState("");
  const target = nodes.find((item) => item.id === targetId);
  return (
    <div className="management-forms">
      <Editor title="新建下级" busy={busy} action={(data) => write("POST", "/nodes", {
        parentId: data.get("parent"), name: data.get("name"),
      })}>
        <Selector label="上级层级" name="parent" items={nodes} text={nodeText} />
        <label>层级名称<input name="name" required maxLength={200} /></label>
      </Editor>
      <Editor title="移动层级" busy={busy} action={(data) => write("PUT", "/nodes/" + id(data.get("target")) + "/state", {
        parentId: data.get("parent"), deleted: false, revision: view.policyRevision,
      })}>
        <Selector label="选择下级" name="target" items={nodes.filter((item) => item.id !== context)} text={nodeText} value={targetId} onChange={setTargetId} />
        <Selector key={targetId} label="移动至" name="parent" items={target ? nodes.filter((item) => !within(item.id, targetId, nodeIndex)) : []} text={nodeText} />
        {target && <button className="secondary" type="button" onClick={() => write("PUT", "/nodes/" + id(targetId) + "/state", {
          parentId: target.parentId, deleted: true, revision: view.policyRevision,
        }, "删除此层级？")}>删除层级</button>}
      </Editor>
    </div>
  );
}
