package com.lazy.examsystem.exam.jobs;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class ExamRuntimeConfiguration {
  @Bean
  @ConditionalOnMissingBean(Clock.class)
  Clock examClock() {
    return Clock.systemUTC();
  }
}
