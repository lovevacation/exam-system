/** 复用层级树的选择与缩进展示。 */
import React, { useState } from "react";
import { ChevronDown, ChevronRight } from "lucide-react";

export function Hierarchy({ nodes, label, selected, onSelect, openDepth = 1 }) {
  const [expanded, setExpanded] = useState({});
  const indexed = new Map(nodes.map((node) => [node.id, node]));
  const children = new Map();
  for (const node of nodes) {
    const parent = indexed.has(node.parentId) ? node.parentId : null;
    if (!children.has(parent)) children.set(parent, []);
    children.get(parent).push(node);
  }
  const ancestors = new Set();
  let parent = indexed.get(selected)?.parentId;
  while (indexed.has(parent) && !ancestors.has(parent)) {
    ancestors.add(parent);
    parent = indexed.get(parent).parentId;
  }

  function branch(items, depth) {
    return <ul className="hierarchy-branch">
      {items.map((node) => {
        const nested = children.get(node.id);
        const open = expanded[node.id] ?? (depth < openDepth || selected === node.id || ancestors.has(node.id));
        const Toggle = open ? ChevronDown : ChevronRight;
        const active = selected === node.id;
        const content = <><span>{node.label}</span>{node.detail && <small>{node.detail}</small>}</>;
        return <li key={node.id}>
          <div className="hierarchy-row">
            {nested && <button className="hierarchy-toggle" type="button" aria-expanded={open}
              aria-label={(open ? "折叠 " : "展开 ") + node.label}
              onClick={() => setExpanded((previous) => ({ ...previous, [node.id]: !open }))}>
              <Toggle size={16} aria-hidden="true" />
            </button>}
            {onSelect && node.selectable !== false
              ? <button className="hierarchy-label" type="button" aria-current={active ? "true" : undefined}
                onClick={() => onSelect(node.id)}>{content}</button>
              : <div className="hierarchy-label">{content}</div>}
          </div>
          {nested && open && branch(nested, depth + 1)}
        </li>;
      })}
    </ul>;
  }

  return <div className="hierarchy" role="group" aria-label={label}>{branch(children.get(null) || [], 0)}</div>;
}
