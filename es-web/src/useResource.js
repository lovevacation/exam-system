/** 统一资源详情的加载、取消与失败状态。 */
import { useEffect, useState } from "react";

export function useResource(call, path) {
  const [state, setState] = useState({ data: null, error: "", loading: Boolean(path) });
  const [version, setVersion] = useState(0);
  useEffect(() => {
    if (!path) return;
    const controller = new AbortController();
    setState({ data: null, error: "", loading: true });
    call(path, { signal: controller.signal })
      .then((data) => {
        if (!controller.signal.aborted) setState({ data, error: "", loading: false });
      })
      .catch((failure) => {
        if (!controller.signal.aborted) setState({ data: null, error: failure.message, loading: false });
      });
    return () => controller.abort();
  }, [call, path, version]);
  return { ...state, retry: () => setVersion((value) => value + 1) };
}
