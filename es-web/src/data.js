/** 提供演示环境使用的本地展示数据。 */
export const types = {
  SINGLE: "单选题",
  MULTIPLE: "多选题",
  BOOLEAN: "判断题",
  FILL: "填空题",
  TEXT: "简答题",
  ORDER: "排序题",
  MATCH: "匹配题",
  COMPOSITE: "组合题",
};
export const difficulty = { EASY: "基础", MEDIUM: "中等", HARD: "较难" };
export const demoOrg = { id: "demo", name: "明德大学" };
export const demoSpaces = [
  { id: "math", name: "高等数学" },
  { id: "computer", name: "计算机基础" },
];
const rows = [
  [
    "下列极限中，哪一项的值为 1？",
    "SINGLE",
    "EASY",
    "极限与连续",
    "math",
    [
      "lim sin x / x（x → 0）",
      "lim x²（x → 0）",
      "lim 1 / x（x → ∞）",
      "lim ln x（x → 1）",
    ],
  ],
  ["判断函数在指定区间上的连续性", "BOOLEAN", "EASY", "极限与连续", "math"],
  [
    "选出可用于求解不定积分的方法",
    "MULTIPLE",
    "MEDIUM",
    "积分学",
    "math",
    ["换元积分法", "分部积分法", "洛必达法则", "部分分式法"],
  ],
  ["求函数 f(x) = x³ − 3x 的极值", "TEXT", "MEDIUM", "导数与微分", "math"],
  ["填入函数 y = e²ˣ 的导数", "FILL", "MEDIUM", "导数与微分", "math"],
  ["分析交错级数的收敛条件", "TEXT", "HARD", "无穷级数", "math"],
  [
    "选择符合先进先出原则的数据结构",
    "SINGLE",
    "EASY",
    "数据结构",
    "computer",
    ["栈", "队列", "树", "集合"],
  ],
];
export const demoQuestions = rows.map(
  ([title, type, level, tag, spaceId, options], index) => ({
    questionId: "demo-" + (index + 1),
    refId: String(index + 1),
    versionNo: index === 0 ? 3 : 1,
    type,
    difficulty: level,
    title,
    tags: [tag],
    spaceId,
    state: "ACTIVE",
    content: {
      title,
      type,
      body: {
        text: title,
        options: options?.map((text, i) => ({ id: String(i + 1), text })),
        blanks: type === "FILL" ? ["导数"] : undefined,
      },
    },
  }),
);
export const demoExam = {
  id: "example",
  title: "高等数学 · 阶段测验",
  phase: "OPEN",
  durationMinutes: 45,
};
export const demoPaper = {
  title: demoExam.title,
  maxScore: 100,
  items: demoQuestions.slice(0, 5).map((q, i) => ({
    position: "q:" + (i + 1),
    content: q.content,
    gradingPoints: { main: 20 },
  })),
};
