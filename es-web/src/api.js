/** 封装 API 请求、浏览器会话和请求编号。 */
export class ApiError extends Error {
  constructor(status, message, requestId = null) {
    super(message);
    this.status = status;
    this.requestId = requestId;
  }
}

export async function request(path, options = {}) {
  const headers = { ...options.headers };
  const method = options.method || "GET";
  if (!["GET", "HEAD", "OPTIONS"].includes(method)) headers["X-Exam-Browser"] = "1";
  const multipart = options.body instanceof FormData;
  if (options.body !== undefined && !multipart) headers["Content-Type"] = "application/json";
  const response = await fetch("/api" + path, {
    method,
    credentials: path.startsWith("/public/platform/resources") ? "omit" : "same-origin",
    headers,
    body: multipart ? options.body : JSON.stringify(options.body),
    signal: options.signal,
  });
  if (!response.ok) {
    const problem = await response.json().catch(() => ({}));
    const messages = {
      401: "登录已失效，请重新登录。",
      403: "当前账号无权执行此操作。",
      503: "服务暂不可用，请稍后重试。",
    };
    throw new ApiError(
      response.status,
      problem.message || messages[response.status] || "请求失败，请稍后重试。",
      response.headers.get("X-Request-Id"),
    );
  }
  if (options.blob) return response.blob();
  const content = await response.text();
  return content ? JSON.parse(content) : null;
}

export function query(params) {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params))
    if (value) search.set(key, value);
  return search.size ? "?" + search : "";
}

export const id = encodeURIComponent;
export const instant = (value) =>
  value
    ? new Date(/Z$|[+-]\d\d:\d\d$/.test(value) ? value : value + "Z").getTime()
    : 0;
