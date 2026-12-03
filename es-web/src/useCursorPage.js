/** 统一游标翻页和请求取消。 */
import { useEffect, useState } from "react";
import { query } from "./api";

const pageSize = 20;

export function useCursorPage(call, path) {
  const [after, setAfter] = useState("");
  const [reload, setReload] = useState(0);
  const [state, setState] = useState({ rows: [], next: null, error: "", busy: true });
  useEffect(() => {
    if (!path) return;
    const controller = new AbortController();
    const separator = path.includes("?") ? "&" : "?";
    setState((current) => ({ ...current, error: "", busy: true }));
    call(path + separator + query({ after, limit: pageSize }).slice(1), { signal: controller.signal })
      .then((page) => {
        if (controller.signal.aborted) return;
        const items = Array.isArray(page) ? page : page.items;
        const next = Array.isArray(page) ? (items.length === pageSize ? items.at(-1).id : null) : page.nextCursor;
        setState((current) => ({
          rows: after ? [...current.rows, ...items] : items,
          next, error: "", busy: false,
        }));
      })
      .catch((failure) => {
        if (!controller.signal.aborted) setState((current) => ({ ...current, error: failure.message, busy: false }));
      });
    return () => controller.abort();
  }, [call, path, after, reload]);
  const retry = () => setReload((value) => value + 1);
  return {
    ...state, more: () => setAfter(state.next), retry,
    refresh: () => { setAfter(""); retry(); },
  };
}
