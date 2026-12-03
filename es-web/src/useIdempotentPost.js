/** 管理可重试写请求使用的幂等标识。 */
import { useCallback, useRef } from "react";

export function useIdempotentPost(call) {
  const attempts = useRef(new Map());
  return useCallback(async (path, body) => {
    // 同一路径、同一请求体的失败重试复用幂等键，收到回执后才清除。
    const signature = JSON.stringify(body);
    const previous = attempts.current.get(path);
    const key = previous?.signature === signature ? previous.key : crypto.randomUUID();
    attempts.current.set(path, { signature, key });
    const result = await call(path, { method: "POST", headers: { "Idempotency-Key": key }, body });
    if (attempts.current.get(path)?.key === key) attempts.current.delete(path);
    return result;
  }, [call]);
}
