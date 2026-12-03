/** 按空间加载目标目录供表单选择。 */
import { useEffect, useState } from "react";
import { query } from "../api";

export function useDirectoryChoices(call, path, needed, refresh = 0) {
  const [state, setState] = useState({ items: [], loading: true, error: "" });
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    if (!needed) return;
    const controller = new AbortController();
    setState((current) => ({ items: current.path === path ? current.items : [], path, loading: true, error: "" }));
    async function load() {
      const all = [];
      const limit = 100;
      for (let offset = 0; ; offset += limit) {
        const page = await call(path + query({ offset, limit }), { signal: controller.signal });
        all.push(...page);
        if (page.length < limit) return all;
      }
    }
    load()
      .then((items) => { if (!controller.signal.aborted) setState({ items, path, loading: false, error: "" }); })
      .catch((failure) => { if (!controller.signal.aborted) setState({ items: [], path, loading: false, error: failure.message }); });
    return () => controller.abort();
  }, [call, path, needed, refresh, attempt]);
  const result = state.path === path ? state : { items: [], loading: needed, error: "" };
  return { ...result, retry: () => setAttempt((value) => value + 1) };
}
