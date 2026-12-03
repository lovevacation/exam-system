/** 按偏移加载列表，取消过期请求并保留当前分页位置。 */
import { useEffect, useState } from "react";
import { query } from "./api";

const PAGE_SIZE = 25;

export function useOffsetList(call, path, refresh = 0) {
  const [offset, setOffset] = useState(0);
  const [result, setResult] = useState(null);
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const current = result?.path === path && result?.refresh === refresh && result?.offset === offset;

  useEffect(() => {
    if (!path) return;
    const controller = new AbortController();
    setError("");
    const delimiter = path.includes("?") ? "&" : "?";
    call(path + delimiter + query({ limit: PAGE_SIZE, offset }).slice(1), { signal: controller.signal })
      .then((items) => {
        if (!controller.signal.aborted) setResult({ items, offset, refresh, path });
      })
      .catch((failure) => {
        if (!controller.signal.aborted) setError(failure.message);
      });
    return () => controller.abort();
  }, [call, path, offset, refresh, attempt]);

  return {
    items: current ? result.items : [],
    loading: Boolean(path) && !current && !error,
    error,
    previous: offset > 0 ? () => setOffset(offset - PAGE_SIZE) : null,
    next: current && result.items.length === PAGE_SIZE ? () => setOffset(offset + PAGE_SIZE) : null,
    retry: () => setAttempt((value) => value + 1),
  };
}
