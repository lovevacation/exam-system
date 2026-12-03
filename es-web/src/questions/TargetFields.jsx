/** 选择题库操作的目标空间与目录。 */
import React, { useState } from "react";
import { id } from "../api";
import { Selector } from "../management/forms";
import { pathName } from "../management/scope";
import { useDirectoryChoices } from "../spaces/useDirectoryChoices";
import { Notice } from "../ui";

export function TargetFields({ base, call, spaces, initialSpace = "", initialDirectory = "", setUnavailable }) {
  const [space, setSpace] = useState(initialSpace);
  const [directory, setDirectory] = useState(initialDirectory || "");
  const choices = useDirectoryChoices(call, base + "/spaces/" + id(space) + "/directories", Boolean(space));
  const index = new Map(choices.items.map((item) => [item.id, item]));

  React.useEffect(() => {
    setUnavailable(Boolean(space) && (choices.loading || Boolean(choices.error)));
  }, [choices.loading, choices.error, setUnavailable, space]);

  return (
    <>
      <Selector label="目标空间" name="targetSpaceId" items={spaces} value={space}
        onChange={(value) => { setSpace(value); setDirectory(""); }} />
      {space && <>
        <Selector label="目标目录（留空为根目录）" name="directoryId" items={choices.items}
          value={directory} onChange={setDirectory} text={(item) => pathName(item, index)} optional />
        {choices.loading && <p role="status">正在读取目录…</p>}
        <Notice error>{choices.error}</Notice>
      </>}
    </>
  );
}

export function targetValues(form) {
  return { targetSpaceId: form.get("targetSpaceId"), directoryId: form.get("directoryId") || null };
}
