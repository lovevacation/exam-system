package com.lazy.examsystem.exam.jobs;

import com.lazy.examsystem.exam.persistence.ClassroomQuizMapper;
import com.lazy.examsystem.exam.service.ClassroomQuizService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 周期性触发课堂小测的截止结算。 */
@Component
public class ClassroomQuizSweep {
  private static final Logger log = LoggerFactory.getLogger(ClassroomQuizSweep.class);
  private final ClassroomQuizMapper mapper;
  private final ClassroomQuizService service;
  private final Clock clock;

  public ClassroomQuizSweep(ClassroomQuizMapper mapper, ClassroomQuizService service, Clock clock) {
    this.mapper = mapper;
    this.service = service;
    this.clock = clock;
  }

  // 每个分派独立结算，学生没有再次打开页面时也能自动收卷。
  @Scheduled(fixedDelay = 5000, initialDelay = 5000)
  public void run() {
    for (var due : mapper.due(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))) {
      try {
        service.reconcile(due);
      } catch (RuntimeException failure) {
        log.warn(
            "Classroom quiz settlement failed for {}: {}",
            due.quizId(),
            failure.getClass().getSimpleName());
      }
    }
  }
}
