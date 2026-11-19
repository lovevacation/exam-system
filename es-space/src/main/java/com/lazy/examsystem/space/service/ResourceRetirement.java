package com.lazy.examsystem.space.service;

import com.lazy.examsystem.persistence.OrgMapper;
import com.lazy.examsystem.space.persistence.RetirementMapper;
import java.time.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;

/** 分批清理失去全部保留关系的资源正文，保留资源标识用于追溯。 */
@Configuration
@EnableScheduling
public class ResourceRetirement {
  private final RetirementMapper db;
  private final OrgMapper orgs;
  private final TransactionTemplate tx;
  private final long grace;

  public ResourceRetirement(
      RetirementMapper db,
      OrgMapper orgs,
      TransactionTemplate tx,
      @Value("${exam.resources.grace-seconds:-1}") long grace) {
    this.db = db;
    this.orgs = orgs;
    this.tx = tx;
    this.grace = grace;
  }

  @Scheduled(fixedDelayString = "${exam.resources.sweep-ms:60000}")
  public void sweep() {
    if (grace < 0) return;
    var now = LocalDateTime.now(ZoneOffset.UTC);
    var cutoff = now.minusSeconds(grace);
    for (var candidate : db.candidates(cutoff)) {
      tx.executeWithoutResult(
          status -> {
            var org = candidate.orgId();
            var id = candidate.resourceId();
            orgs.lock(org);
            // 候选查询在事务外运行，取得机构锁后重查引用、持有和资源状态。
            var current = db.eligible(org, id);
            if (current == null) return;
            // 首次发现无保留关系时开始计时，宽限期满后再清理。
            if (current.observedAt() == null) {
              db.mark(org, id, now);
              return;
            }
            if (current.observedAt().isAfter(cutoff)) return;
            switch (current.type()) {
              case "QUESTION" -> {
                db.clearQuestion(org, id);
                db.clearDrafts(org, id);
                db.releaseQuestion(org, id);
              }
              case "SNAPSHOT" -> {
                db.clearSnapshot(org, id);
                db.releaseSnapshot(org, id);
              }
              case "ATTEMPT" -> db.clearAttempt(org, id);
              default -> throw new IllegalStateException("Unknown resource type");
            }
            db.retire(org, id);
            db.clearOrphans(org);
          });
    }
  }
}
