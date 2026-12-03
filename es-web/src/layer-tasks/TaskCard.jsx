/** 展示考生可进入的任务及其状态。 */
import React, { useEffect, useState } from "react";
import { CalendarDays } from "lucide-react";
import { displayTime } from "../exam-organizer/model";

// 只在最近的开放或截止时刻刷新列表，回到页面时重新同步浏览器时间。
export function useTaskClock(boundaries) {
  const [now, setNow] = useState(Date.now);
  const next = boundaries.reduce((earliest, time) =>
    time > now && time < earliest ? time : earliest, Infinity);

  useEffect(() => {
    const refresh = () => setNow(Date.now());
    window.addEventListener("focus", refresh);
    return () => window.removeEventListener("focus", refresh);
  }, []);

  useEffect(() => {
    if (!Number.isFinite(next)) return;
    const timer = setTimeout(() => setNow(Date.now()), Math.min(2147483647, Math.max(1, next - Date.now())));
    return () => clearTimeout(timer);
  }, [next, now]);

  return now;
}

export function TaskCard({ title, status, tone, Icon, children, action, footer }) {
  return <article className="task-card">
    <header className="task-card-header">
      <span className="task-icon" aria-hidden="true"><Icon size={23} /></span>
      <h2>{title}</h2>
      <span className={"task-status " + (tone || "")} aria-live="polite">{status}</span>
    </header>
    <div className="task-card-body">{children}</div>
    {(action || footer) && <footer className="task-card-footer">
      {footer}{action && <div className="task-card-action">{action}</div>}
    </footer>}
  </article>;
}

export function TaskSchedule({ start, end }) {
  if (!start && !end) return null;
  return <dl className="task-schedule">
    {start && <div><dt><CalendarDays size={15} aria-hidden="true" /> 开始</dt><dd>{displayTime(start)}</dd></div>}
    {end && <div><dt><CalendarDays size={15} aria-hidden="true" /> 截止</dt><dd>{displayTime(end)}</dd></div>}
  </dl>;
}
