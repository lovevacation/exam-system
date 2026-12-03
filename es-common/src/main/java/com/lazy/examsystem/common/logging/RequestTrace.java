package com.lazy.examsystem.common.logging;

import org.slf4j.MDC;

/** 在 HTTP 请求和持久化评分任务中使用同一个请求编号。 */
public final class RequestTrace implements AutoCloseable {
  private static final String KEY = "request_id";
  private final String previous;

  public RequestTrace(String id) {
    previous = current();
    set(id);
  }

  public static String current() {
    return MDC.get(KEY);
  }

  private static void set(String id) {
    if (id == null) MDC.remove(KEY);
    else MDC.put(KEY, id);
  }

  @Override
  public void close() {
    set(previous);
  }
}
