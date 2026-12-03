package com.lazy.examsystem.exam.jobs;

import com.lazy.examsystem.common.logging.RequestTrace;
import com.lazy.examsystem.exam.persistence.SubmissionJobMapper;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 从数据库补充有界执行队列。进程内只存任务描述，数据库记录用于重启恢复。 */
@Component
@ConditionalOnProperty(
    name = "exam.submission-queue.enabled", havingValue = "true", matchIfMissing = true)
public class SubmissionWorker implements AutoCloseable {
  private static final Logger log = LoggerFactory.getLogger(SubmissionWorker.class);
  private final SubmissionJobMapper queue;
  private final SubmissionProcessor processor;
  private final Clock clock;
  private final ThreadPoolExecutor executor;
  private final int capacity;
  // 同一进程内去重。跨实例同时拿到同一任务时，写入端通过行锁和修订保护成绩。
  private final Set<Key> inFlight = ConcurrentHashMap.newKeySet();

  private record Key(String orgId, String attemptId) {}

  public SubmissionWorker(
      SubmissionJobMapper queue, SubmissionProcessor processor, Clock clock,
      @Value("${exam.submission-queue.workers:2}") int workers,
      @Value("${exam.submission-queue.memory-capacity:64}") int waiting) {
    this.queue = queue;
    this.processor = processor;
    this.clock = clock;
    this.capacity = Math.addExact(workers, waiting);
    this.executor = new ThreadPoolExecutor(workers, workers, 0, TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(waiting));
  }

  @Scheduled(fixedDelayString = "${exam.submission-queue.poll-ms:500}")
  public void run() {
    if (executor.isShutdown() || inFlight.size() >= capacity) return;
    var now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    // 待执行或正在执行的任务仍留在库中，扫描时需跳过本进程已处理中的记录。
    for (var job : queue.due(now, capacity)) {
      var key = new Key(job.orgId(), job.attemptId());
      if (!inFlight.add(key)) continue;
      try {
        executor.execute(() -> {
          try {
            processor.process(job);
          } catch (RuntimeException failure) {
            // 保存失败状态的操作失败时，原任务仍可由队列重新读取。
            try (var trace = new RequestTrace(job.requestId())) {
              log.atError().addKeyValue("attempt_id", job.attemptId())
                  .addKeyValue("error_type", failure.getClass().getSimpleName())
                  .log("scoring_outcome_write_failed");
            }
          } finally {
            inFlight.remove(key);
          }
        });
      } catch (RejectedExecutionException rejected) {
        inFlight.remove(key);
        return; // The persistent task is still available on the next poll.
      }
    }
  }

  @Override
  @PreDestroy
  public void close() {
    executor.shutdown();
    try {
      if (!executor.awaitTermination(5, TimeUnit.SECONDS)) executor.shutdownNow();
    } catch (InterruptedException interrupted) {
      executor.shutdownNow();
      Thread.currentThread().interrupt();
    }
  }
}
