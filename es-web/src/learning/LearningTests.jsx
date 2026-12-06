/** 配置并启动可重做的个人自测计划。 */
import React, { useState } from "react";
import { id, instant } from "../api";
import { displayTime } from "../exam-organizer/model";
import { useTaskClock } from "../layer-tasks/TaskCard";
import { Notice, PageControls } from "../ui";
import { useCursorPage } from "../useCursorPage";
import { learningStatus } from "./model";

const timings = {
  FREE: "自由作答",
  WINDOW: "固定时间段",
  FROM_START: "从开始计时",
  WINDOW_AND_LIMIT: "时间段与个人限时",
};

export const initialTestSettings = {
  title: "", timing: "FREE", opensAt: "", closesAt: "", minutes: "20", attempts: "3", redraw: false,
  feedback: "IMMEDIATE",
};

export function TestSettings({ value, onChange, busy }) {
  const change = (key, next) => onChange({ ...value, [key]: next });
  const window = value.timing === "WINDOW" || value.timing === "WINDOW_AND_LIMIT";
  const timed = value.timing === "FROM_START" || value.timing === "WINDOW_AND_LIMIT";
  return <fieldset className="question-subcard question-fields" disabled={busy}>
    <legend>自测计划</legend>
    <label>计划名称<input value={value.title} maxLength={200} required
      onChange={(e) => change("title", e.target.value)} /></label>
    <label>作答时间<select value={value.timing} onChange={(e) => change("timing", e.target.value)}>
      {Object.entries(timings).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
    </select></label>
    {window && <div className="question-line">
      <label>开放时间<input type="datetime-local" step="1" required value={value.opensAt}
        onChange={(e) => change("opensAt", e.target.value)} /></label>
      <label>统一结束时间<input type="datetime-local" step="1" required value={value.closesAt}
        onChange={(e) => change("closesAt", e.target.value)} /></label>
    </div>}
    {timed && <label>每次限时（分钟）<input type="number" min={1} max={1440} required value={value.minutes}
      onChange={(e) => change("minutes", e.target.value)} /></label>}
    <label>作答次数上限<input type="number" min={1} max={100} required value={value.attempts}
      onChange={(e) => change("attempts", e.target.value)} /></label>
    <label>重做题目<select value={value.redraw ? "redraw" : "reuse"}
      onChange={(e) => change("redraw", e.target.value === "redraw")}>
      <option value="reuse">沿用首次选题</option>
      <option value="redraw">按策略重新选题</option>
    </select></label>
    {window && <label>参考反馈<select value={value.feedback} onChange={(e) => change("feedback", e.target.value)}>
      <option value="IMMEDIATE">交卷后开放</option>
      <option value="AFTER_WINDOW">统一结束后开放</option>
    </select></label>}
  </fieldset>;
}

export function LearningTests({ base, call, open, canLearn, refresh, planCreated }) {
  const path = base + "/test-plans";
  const page = useCursorPage(call, path);
  const now = useTaskClock(page.rows.flatMap(({ settings, latest }) =>
    [settings.opensAt, settings.closesAt, latest?.answerDeadline].map(instant)));
  const [starting, setStarting] = useState(false);
  const [error, setError] = useState("");

  React.useEffect(() => { if (refresh) page.refresh(); }, [refresh]);

  async function start(plan) {
    setStarting(true);
    setError("");
    try {
      const record = await call(path + "/" + id(plan.id) + "/attempts", {
        method: "POST", body: { previousAttemptId: plan.latestAttemptId },
      });
      open({ id: record.id });
    } catch (failure) {
      setError(failure.message);
      page.refresh();
    } finally {
      setStarting(false);
    }
  }

  return <section className="platform-card question-fields">
    <div className="question-section-heading">
      <h2>自测计划</h2>
      <button type="button" className="secondary" disabled={page.busy || starting} onClick={page.refresh}>刷新计划</button>
    </div>
    <Notice>{planCreated}</Notice>
    <Notice error>{error}</Notice>
    {!page.busy && !page.error && !page.rows.length && <p>暂无可重复启动的自测计划。</p>}
    <ul className="space-records">{page.rows.map((plan) => {
      const settings = plan.settings;
      const active = plan.latest?.state === "ACTIVE" && now < instant(plan.latest.answerDeadline);
      const openWindow = (!settings.opensAt || now >= instant(settings.opensAt))
        && (!settings.closesAt || now < instant(settings.closesAt));
      const canStart = openWindow && plan.attemptsStarted < settings.maxAttempts;
      return <li key={plan.id}>
        <div><strong>{plan.title}</strong>
          <small>{timings[settings.timing]} · 已用 {plan.attemptsStarted} / {settings.maxAttempts} 次
            {settings.durationSeconds && " · 每次最多 " + (settings.durationSeconds / 60) + " 分钟"}</small>
          {settings.opensAt && <small>{displayTime(settings.opensAt)} 至 {displayTime(settings.closesAt)}</small>}
          {plan.latest && <small>最近一次 · {learningStatus(plan.latest)}</small>}
        </div>
        <div className="platform-actions">
          {plan.latest && <button type="button" className="secondary" disabled={starting}
            onClick={() => open({ id: plan.latest.id })}>{active ? "继续自测" : "查看最近答卷"}</button>}
          {!active && canLearn && <button type="button" className="secondary"
            disabled={starting || !canStart} onClick={() => start(plan)}>
            {plan.attemptsStarted ? "再次开始" : "开始计划自测"}
          </button>}
        </div>
      </li>;
    })}</ul>
    <PageControls page={page} label="自测计划" />
  </section>;
}
