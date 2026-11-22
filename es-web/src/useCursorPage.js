import { useEffect, useState } from "react";
import { query } from "./api";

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
