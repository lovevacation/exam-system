package com.lazy.examsystem.exam.jobs;

import com.lazy.examsystem.common.logging.RequestTrace;
import com.lazy.examsystem.exam.persistence.SubmissionJobMapper;
import com.lazy.examsystem.exam.service.AttemptService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 执行持久化评分任务，并按失败次数重试或暂停。 */
@Component
public class SubmissionProcessor {
  private static final Logger log = LoggerFactory.getLogger(SubmissionProcessor.class);
  private final SubmissionJobMapper queue;
  private final AttemptService attempts;
  private final Clock clock;
  private final int maxRetries;

  public SubmissionProcessor(
      SubmissionJobMapper queue, AttemptService attempts, Clock clock,
      @Value("${exam.submission-queue.max-retries:3}") int maxRetries) {
    if (maxRetries < 0) throw new IllegalArgumentException("Scoring retries cannot be negative");
    this.queue = queue;
    this.attempts = attempts;
    this.clock = clock;
    this.maxRetries = maxRetries;
  }

  public void process(SubmissionJobMapper.Job job) {
    try (var trace = new RequestTrace(job.requestId())) {
      try {
        if (attempts.finishSubmission(job)) {
          log.atInfo().addKeyValue("attempt_id", job.attemptId())
              .addKeyValue("recovery_revision", job.recoveryRevision()).log("scoring_completed");
        }
      } catch (RuntimeException failure) {
        var now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        // 失败计数采用本次执行之前的值，防止旧任务覆盖已恢复的任务。
        boolean paused = job.failures() >= maxRetries;
        var next = now.plusSeconds(Math.min(60, 1L << Math.min(6, job.failures())));
        String error = failure.getClass().getSimpleName();
        if (queue.recordFailure(job, next, paused ? now : null, error) > 0) {
          log.atWarn().addKeyValue("attempt_id", job.attemptId())
              .addKeyValue("failure_count", job.failures() + 1)
              .addKeyValue("paused", paused)
              .addKeyValue("error_type", error).log("scoring_failed");
        }
      }
    }
  }
}
