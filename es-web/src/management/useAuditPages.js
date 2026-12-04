/** 缓存已读审计页，以末行时间和编号继续查询。调用组件在机构或管理范围变化时重新挂载。 */
import { useEffect, useState } from "react";
import { query } from "../api";

const pageSize = 20;

export function useAuditPages(call, path) {
  const [pages, setPages] = useState([]);
  const [index, setIndex] = useState(0);
  const [version, setVersion] = useState(0);
  const [error, setError] = useState("");
  const page = pages[index];
  const boundary = pages[index - 1]?.[pageSize - 1];

  useEffect(() => {
    if (page) return;
    const controller = new AbortController();
    const params = query({ limit: pageSize + 1, beforeAt: boundary?.occurredAt, beforeId: boundary?.id });
    call(path + (path.includes("?") ? "&" : "?") + params.slice(1), { signal: controller.signal })
      .then((items) => {
        if (!controller.signal.aborted) setPages((loaded) => [...loaded, items]);
      })
      .catch((failure) => {
        if (!controller.signal.aborted) setError(failure.message);
      });
    return () => controller.abort();
  }, [call, path, page, boundary, version]);

  function navigate(to) {
    setError("");
    setIndex(to);
  }

  return {
    rows: page?.slice(0, pageSize), error,
    previous: index > 0 ? () => navigate(index - 1) : null,
    next: page?.length > pageSize ? () => navigate(index + 1) : null,
    refresh: () => {
      navigate(0);
      setPages([]);
      setVersion((value) => value + 1);
    },
  };
}
