package com.lazy.examsystem.exam.domain;

import java.time.LocalDateTime;

/** 按服务端时钟判断开放和封卷边界。 */
public final class AttemptTiming {
  private AttemptTiming() {}

  public static boolean canStart(LocalDateTime now, LocalDateTime opens, LocalDateTime closes) {
    return (opens == null || !now.isBefore(opens)) && (closes == null || now.isBefore(closes));
  }

  public static LocalDateTime deadline(LocalDateTime start, LocalDateTime closes, Integer durationSeconds) {
    if (durationSeconds == null) return closes;
    var timedEnd = start.plusSeconds(durationSeconds);
    return closes != null && closes.isBefore(timedEnd) ? closes : timedEnd;
  }
}
