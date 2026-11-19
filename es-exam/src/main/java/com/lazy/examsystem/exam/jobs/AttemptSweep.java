package com.lazy.examsystem.exam.jobs;

import com.lazy.examsystem.exam.persistence.AttemptMapper;
import com.lazy.examsystem.exam.service.AttemptService;
import java.time.*;
import org.slf4j.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 补齐无人请求时的自动收卷与缺考记录，截止判断也会在业务入口执行。 */
@Component
@ConditionalOnProperty(
    name = "exam.attempts.sweep-enabled",
    havingValue = "true",
    matchIfMissing = true)
public class AttemptSweep {
  private static final Logger log = LoggerFactory.getLogger(AttemptSweep.class);
  private final AttemptMapper db;
  private final AttemptService service;
  private final Clock clock;

  public AttemptSweep(AttemptMapper db, AttemptService service, Clock clock) {
    this.db = db;
    this.service = service;
    this.clock = clock;
  }

  @Scheduled(
      fixedDelayString = "${exam.attempts.sweep-delay-ms:30000}",
      initialDelayString = "${exam.attempts.sweep-delay-ms:30000}")
  public void run() {
    for (var due : db.due(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC), 100)) {
      try {
        service.reconcileMember(due.orgId(), due.examId(), due.memberId());
      } catch (RuntimeException e) {
        log.warn("Exam deadline reconciliation failed: {}", e.getClass().getSimpleName());
      }
    }
  }
}
