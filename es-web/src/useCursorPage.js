/** 按当前列表加载下一页，重试和重新打开时分别沿用或重置游标。 */
import { useEffect, useState } from "react";
import { query } from "./api";

const pageSize = 20;
const firstPage = (path) => ({ path, after: "", previousRows: [] });

export function useCursorPage(call, path) {
  const [request, setRequest] = useState(() => firstPage(path));
  const [result, setResult] = useState(null);

  useEffect(() => {
    if (request.path !== path) {
      setRequest(firstPage(path));
      return;
    }
    if (!path) return;
    const controller = new AbortController();
    const separator = path.includes("?") ? "&" : "?";
    call(path + separator + query({ after: request.after, limit: pageSize }).slice(1), { signal: controller.signal })
      .then((page) => {
        if (controller.signal.aborted) return;
        const items = Array.isArray(page) ? page : page.items;
        const next = Array.isArray(page) ? (items.length === pageSize ? items.at(-1).id : null) : page.nextCursor;
        setResult({ request, rows: [...request.previousRows, ...items], next, error: "" });
      })
      .catch((failure) => {
        if (!controller.signal.aborted) {
          setResult({ request, rows: request.previousRows, next: null, error: failure.message });
        }
      });
    return () => controller.abort();
  }, [call, path, request]);

  const current = request.path === path;
  const loaded = current && result?.request === request;
  return {
    rows: loaded ? result.rows : current ? request.previousRows : [],
    next: loaded ? result.next : null,
    error: loaded ? result.error : "",
    busy: Boolean(path) && !loaded,
    more: () => setRequest({ path, after: result.next, previousRows: result.rows }),
    retry: () => setRequest({ ...request }),
    refresh: () => setRequest(firstPage(path)),
  };
}
