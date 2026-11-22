import { useCallback, useRef } from "react";

export function useIdempotentPost(call) {
  const attempts = useRef(new Map());
  return useCallback(async (path, body) => {
    const signature = JSON.stringify(body);
    const previous = attempts.current.get(path);
    const key = previous?.signature === signature ? previous.key : crypto.randomUUID();
    attempts.current.set(path, { signature, key });
    const result = await call(path, { method: "POST", headers: { "Idempotency-Key": key }, body });
    if (attempts.current.get(path)?.key === key) attempts.current.delete(path);
    return result;
  }, [call]);
}
