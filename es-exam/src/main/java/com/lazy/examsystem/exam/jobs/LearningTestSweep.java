package com.lazy.examsystem.exam.jobs;

import com.lazy.examsystem.exam.persistence.LearningMapper;
import com.lazy.examsystem.exam.service.LearningService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 按服务端截止时间收卷，单份答卷失败时保留记录供下轮重试。 */
@Component
public class LearningTestSweep {
  private static final Logger log = LoggerFactory.getLogger(LearningTestSweep.class);
  private final LearningMapper db;
  private final LearningService service;
  private final Clock clock;

  public LearningTestSweep(LearningMapper db, LearningService service, Clock clock) {
    this.db = db;
    this.service = service;
    this.clock = clock;
  }

  @Scheduled(fixedDelayString = "${exam.learning.auto-submit-ms:5000}")
  public void closeDue() {
    for (var due : db.due(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))) {
      try {
        service.closeDue(due);
      } catch (RuntimeException failure) {
        log.atWarn().addKeyValue("learning_run_id", due.id())
            .addKeyValue("error_type", failure.getClass().getSimpleName()).log("learning_test_auto_submit_failed");
      }
    }
  }
}
