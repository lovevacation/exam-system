/** 把所选管理节点映射到操作范围。 */
export function pathName(node, index, separator = " / ") {
  const parts = [];
  const seen = new Set();
  while (node && !seen.has(node.id)) {
    seen.add(node.id);
    parts.unshift(node.name);
    node = index.get(node.parentId);
  }
  return parts.join(separator);
}

export function within(nodeId, ancestor, index) {
  const seen = new Set();
  while (nodeId && !seen.has(nodeId)) {
    if (nodeId === ancestor) return true;
    seen.add(nodeId);
    nodeId = index.get(nodeId)?.parentId;
  }
  return false;
}
