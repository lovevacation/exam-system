package com.lazy.examsystem.exam.model;

import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.exam.domain.AttemptTiming;
import com.lazy.examsystem.exam.service.LearningService.Pick;
import com.lazy.examsystem.exam.service.LearningService.View;
import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import java.util.List;

/** 个人自测的可重复计划及当前答卷。 */
public final class LearningTest {
  private LearningTest() {}

  public enum Timing { FREE, WINDOW, FROM_START, WINDOW_AND_LIMIT }
  public enum Feedback { IMMEDIATE, AFTER_WINDOW }

  public record Settings(
      @NotNull Timing timing,
      LocalDateTime opensAt,
      LocalDateTime closesAt,
      @Min(1) @Max(86400) Integer durationSeconds,
      @NotNull @Min(1) @Max(100) Integer maxAttempts,
      boolean redraw,
      Feedback feedback) {

    public Settings {
      if (feedback == null) feedback = Feedback.IMMEDIATE;
    }

    public void validate() {
      require(timing != null && maxAttempts != null && maxAttempts >= 1 && maxAttempts <= 100,
          400, "作答方式或次数不合法");
      boolean window = timing == Timing.WINDOW || timing == Timing.WINDOW_AND_LIMIT;
      boolean limited = timing == Timing.FROM_START || timing == Timing.WINDOW_AND_LIMIT;
      require(window ? opensAt != null && closesAt != null && opensAt.isBefore(closesAt)
              && opensAt.getNano() == 0 && closesAt.getNano() == 0
              : opensAt == null && closesAt == null,
          400, "开放时间需精确到秒，结束时间须晚于开始");
      require(feedback != Feedback.AFTER_WINDOW || window, 400, "延后反馈须配置固定结束时间");
      require(limited ? durationSeconds != null && durationSeconds >= 1 && durationSeconds <= 86400
              : durationSeconds == null,
          400, "每次作答时限不合法");
    }

    public LocalDateTime deadline(LocalDateTime start, int defaultSeconds) {
      Integer seconds = timing == Timing.FREE ? Integer.valueOf(defaultSeconds) : durationSeconds;
      return AttemptTiming.deadline(start, closesAt, seconds);
    }
  }

  public record Selection(
      @Size(max = 50) List<Pick> items,
      @Size(max = 50) List<@NotBlank @Size(max = 36) String> wrongQuestionIds,
      @Size(max = 40) String selectionStrategy, @Min(1) @Max(50) Integer questionCount,
      @Min(0) @Max(100) Integer wrongPercent) {}

  public record Entry(String id, String title, Settings settings, int attemptsStarted,
      String latestAttemptId, View latest, boolean canStart) {}
}
