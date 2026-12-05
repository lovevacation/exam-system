/** 从已判分的本人记录标记一道错题。 */
import React, { useState } from "react";
import { id } from "../api";
import { Notice } from "../ui";

export const notebookPath = (org) => "/organizations/" + id(org) + "/learning/wrong-questions";

export const hasWrongScore = (marks) => marks?.some((item) => item.earnedScore != null && item.earnedScore < item.maxScore);

export function MarkWrongButton({ call, org, source, activityId, attemptId, position }) {
  const [status, setStatus] = useState("");
  const [error, setError] = useState("");

  async function mark() {
    setStatus("saving");
    setError("");
    try {
      await call(notebookPath(org), { method: "POST", body: { source, activityId, attemptId, position } });
      setStatus("saved");
    } catch (failure) {
      setError(failure.message);
      setStatus("");
    }
  }

  return <div>
    <button type="button" className="secondary" disabled={Boolean(status)} onClick={mark}>
      {status === "saved" ? "已标记错题" : status === "saving" ? "正在标记…" : "标记错题"}
    </button>
    <Notice error>{error}</Notice>
  </div>;
}
