/** 归一化题型数据，供草稿编辑和提交复用。 */
export function emptyQuestion(type) {
  return { type, title: "", tags: [], difficulty: null, body: {}, solution: {}, analysis: "" };
}

export function forSave(content) {
  const body = { ...content.body };
  const solution = { ...content.solution };
  if (body.children) {
    body.children = body.children.map((child) => ({ ...child, content: forSave(child.content) }));
  }
  if (content.type === "FILL" && solution.blanks) {
    solution.blanks = Object.fromEntries(Object.entries(solution.blanks).map(([id, answer]) => [
      id, { ...answer, accepted: (answer.accepted || []).filter((text) => text.trim()) },
    ]));
  }
  return { ...content, tags: (content.tags || []).filter((tag) => tag.trim()), body, solution };
}

export function answerFiles(content) {
  const files = content.solution?.attachments || [];
  return [...files, ...(content.body?.children || []).flatMap((item) => answerFiles(item.content))];
}
