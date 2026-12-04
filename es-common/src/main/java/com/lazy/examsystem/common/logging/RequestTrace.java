package com.lazy.examsystem.common.logging;

import org.slf4j.MDC;

/** 在 HTTP 请求和持久化评分任务中使用同一个请求编号。 */
public final class RequestTrace implements AutoCloseable {
  private static final String KEY = "request_id";
  private static final String SUBMISSION = "submission_request_id";
  private final String previous;
  private final String previousSubmission;

  public RequestTrace(String id) {
    this(id, null);
  }

  public RequestTrace(String id, String submissionId) {
    previous = current();
    previousSubmission = MDC.get(SUBMISSION);
    set(KEY, id);
    set(SUBMISSION, submissionId);
  }

  public static String current() {
    return MDC.get(KEY);
  }

  private static void set(String key, String id) {
    if (id == null) MDC.remove(key);
    else MDC.put(key, id);
  }

  @Override
  public void close() {
    set(KEY, previous);
    set(SUBMISSION, previousSubmission);
  }
}
