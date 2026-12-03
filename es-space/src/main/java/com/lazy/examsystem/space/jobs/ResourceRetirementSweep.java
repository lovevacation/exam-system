package com.lazy.examsystem.space.jobs;

import com.lazy.examsystem.space.service.ResourceRetirement;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 周期性触发空间清理，资源锁和事务由清理服务管理。 */
@Component
public class ResourceRetirementSweep {
  private final ResourceRetirement retirement;

  public ResourceRetirementSweep(ResourceRetirement retirement) {
    this.retirement = retirement;
  }

  @Scheduled(fixedDelayString = "${exam.resources.sweep-ms:60000}")
  public void run() {
    retirement.sweep();
  }
}
