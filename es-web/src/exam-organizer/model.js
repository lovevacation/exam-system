import { useEffect, useState } from "react";
import { instant, query } from "../api";

export const states = {
  DRAFT: "草稿", PUBLISHED: "已发布", UPCOMING: "待开考",
  RUNNING: "考试中", ENDED: "已结束", CANCELLED: "已取消",
};
export const participation = {
  NOT_STARTED: "未开始", IN_PROGRESS: "作答中", SUBMITTED: "已交卷", ABSENT: "缺考",
};

export const displayTime = (value) => new Date(instant(value)).toLocaleString();
export const coordinateLabel = (option) => option.nodePath.join(" / ") + " · " + option.roleName;

function localField(value) {
  const local = new Date(instant(value));
  local.setUTCMinutes(local.getUTCMinutes() - local.getTimezoneOffset());
  return local.toISOString().slice(0, 19);
}

export function configFields(exam) {
  return exam ? {
    title: exam.title,
    snapshotId: exam.snapshotId,
    startAt: localField(exam.startAt),
    endAt: localField(exam.endAt),
    durationMinutes: exam.durationMinutes,
    selectors: exam.selectors,
  } : { title: "", snapshotId: "", startAt: "", endAt: "", durationMinutes: 60, selectors: [] };
}

// 保留未调整时间的 UTC 值，避免夏令时回拨时将同一钟点改到另一个时刻。
function utcField(value, original) {
  const normalized = value.length === 16 ? value + ":00" : value;
  if (original && normalized === localField(original)) return original;
  const timestamp = new Date(value).getTime();
  if (!Number.isFinite(timestamp)) throw new Error("请输入有效的考试时间。");
  const utc = new Date(timestamp).toISOString().slice(0, 19);
  if (localField(utc) !== normalized) throw new Error("所选时间在当前时区不存在，请调整时间。");
  return utc;
}

export function examConfig(fields, saved) {
  if (!fields.title.trim()) throw new Error("请输入考试名称。");
  if (!fields.snapshotId) throw new Error("请选择整卷快照。");
  if (!fields.selectors.length) throw new Error("请至少选择一个候选层级和身份。");
  const startAt = utcField(fields.startAt, saved?.startAt);
  const endAt = utcField(fields.endAt, saved?.endAt);
  if (instant(endAt) <= instant(startAt)) throw new Error("考试结束时间必须晚于开始时间。");
  return {
    ...fields, title: fields.title.trim(), durationMinutes: Number(fields.durationMinutes),
    startAt, endAt,
  };
}

export function useCursorPage(call, path) {
  const [after, setAfter] = useState("");
  const [reload, setReload] = useState(0);
  const [state, setState] = useState({ rows: [], next: null, error: "", busy: true });
  useEffect(() => {
    const controller = new AbortController();
    const separator = path.includes("?") ? "&" : "?";
    setState((current) => ({ ...current, error: "", busy: true }));
    call(path + separator + query({ after, limit: 20 }).slice(1), { signal: controller.signal })
      .then((page) => {
        if (!controller.signal.aborted) setState((current) => ({
          rows: after ? [...current.rows, ...page.items] : page.items,
          next: page.nextCursor, error: "", busy: false,
        }));
      })
      .catch((failure) => {
        if (!controller.signal.aborted) setState((current) => ({ ...current, error: failure.message, busy: false }));
      });
    return () => controller.abort();
  }, [call, path, after, reload]);
  return { ...state, more: () => setAfter(state.next), retry: () => setReload((value) => value + 1) };
}
