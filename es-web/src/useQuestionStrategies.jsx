/** 从服务端读取当前业务可用的策略，第一项为默认策略。 */
import React, { useState } from "react";
import { id } from "./api";
import { useResource } from "./useResource";

export function useQuestionStrategies(call, org, scope, pool, defaultId) {
  const resource = useResource(call, org ? "/organizations/" + id(org) + "/learning/selection-strategies" : "");
  const [selected, select] = useState("");
  const options = (resource.data?.[scope] || []).filter((option) => !pool || option.pool === pool);
  const option = options.find((entry) => entry.id === selected)
    || options.find((entry) => entry.id === defaultId) || options[0];
  return { ...resource, options, select, option, selected: option?.id };
}

export function QuestionStrategyPicker({ strategies, disabled, label = "选题策略", onChange }) {
  if (strategies.options.length < 2) return null;
  return <label>{label}<select value={strategies.selected} disabled={disabled} onChange={(event) => {
    strategies.select(event.target.value);
    onChange?.();
  }}>
    {strategies.options.map((strategy) => <option key={strategy.id} value={strategy.id}>{strategy.label}</option>)}
  </select></label>;
}
