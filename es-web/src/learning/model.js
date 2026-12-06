/** 提供练习状态、作答和成绩的显示规则。 */
export const learningModes = { PRACTICE: "单题练习", SELF_TEST: "自测" };

export function learningStatus(record) {
  if (record.state === "EXPIRED") return record.finishedAt ? "成绩已到期" : "作答已到期";
  if (record.state === "INTERRUPTED") return "会话已中断";
  if (record.state === "ACTIVE") return "作答中";
  if (record.state === "SETTLING") return "等待自动交卷";
  if (record.total != null) return "已评分";
  if (record.marks.some((item) => item.method === "PENDING")) return "待自评";
  return "已提交";
}

export function scoreValid(value, max = 9999999999.99) {
  return /^\d+(\.\d{1,2})?$/.test(value) && Number(value) <= max;
}

export function mergeFeedback(question, feedback) {
  return {
    ...question,
    solution: feedback?.solution,
    analysis: feedback?.analysis,
    body: {
      ...question.body,
      children: (question.body?.children || []).map((child) => ({
        id: child.id,
        content: mergeFeedback(child.content, feedback?.children?.[child.id]),
      })),
    },
  };
}
