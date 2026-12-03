/** 提供试卷草稿、结构和题槽的默认数据转换。 */
export const structureId = () => crypto.randomUUID().replaceAll("-", "");

export const paperStates = { DRAFT: "编辑中", COMPLETED: "已保存快照" };

export function paperPositions(structure) {
  let number = 0;
  return (structure.sections || []).flatMap((section) =>
    (section.groups || []).flatMap((group) => Array.from({ length: group.count }, (_, index) => ({
      key: group.id + ":" + (index + 1),
      number: ++number,
      section: section.title,
      sectionId: section.id,
      group,
    }))),
  );
}

export function moveItem(items, index, direction) {
  const next = [...items];
  const destination = index + direction;
  [next[destination], next[index]] = [next[index], next[destination]];
  return next;
}

export function paperEnvelope(title, layout) {
  function sources(items) {
    return items.map(({ spaceId, directoryId, weight }) => ({
      spaceId, directoryId: directoryId || null, weight: weight === "" ? "1" : weight,
    }));
  }
  return {
    title,
    structure: {
      sources: sources(layout.sources),
      sections: layout.sections.map((section) => ({
        id: section.id,
        title: section.title,
        groups: section.groups.map((group) => {
          const scores = group.scoring.map(({ key, score }) => [key.trim(), score]);
          if (scores.some(([key, score]) => !key || score === "")
              || new Set(scores.map(([key]) => key)).size !== scores.length) {
            throw new Error("细项分值须逐项填写，且计分键不能重复。");
          }
          return {
            id: group.id, type: group.type, count: Number(group.count), maxScore: group.maxScore,
            difficulty: group.difficulty || null, tags: group.tags.split("\n").map((tag) => tag.trim()).filter(Boolean),
            detailScores: Object.fromEntries(scores),
            sources: group.sources === null ? null : sources(group.sources),
          };
        }),
      })),
    },
  };
}

export function editableLayout(structure) {
  const withKeys = (sources) => sources.map((source) => ({ ...source, clientId: structureId() }));
  return {
    sources: withKeys(structure.sources || []),
    sections: (structure.sections || []).map((section) => ({
      ...section,
      groups: (section.groups || []).map((group) => ({
        ...group,
        sources: group.sources == null ? null : withKeys(group.sources),
        tags: (group.tags || []).join("\n"),
        scoring: Object.entries(group.detailScores || {}).map(([key, score]) => ({ id: structureId(), key, score })),
      })),
    })),
  };
}
