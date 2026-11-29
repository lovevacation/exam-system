package com.lazy.examsystem.exam.jobs;

import com.lazy.examsystem.exam.persistence.SubmissionJobMapper;
import com.lazy.examsystem.exam.service.AttemptService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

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
    try {
      attempts.finishSubmission(job);
    } catch (RuntimeException failure) {
      var now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
      // failures 是本次执行前的失败次数。达到重试上限后仍保留任务，供负责人恢复。
      boolean paused = job.failures() >= maxRetries;
      var next = now.plusSeconds(Math.min(60, 1L << Math.min(6, job.failures())));
      String error = failure.getClass().getSimpleName();
      if (queue.recordFailure(job, next, paused ? now : null, error) > 0)
        log.warn("Exam scoring attempt {} failed (failure {}, paused={}): {}",
            job.attemptId(), job.failures() + 1, paused, error);
    }
  }
}
