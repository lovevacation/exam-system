package com.lazy.examsystem.space.service;

import com.lazy.examsystem.persistence.OrgMapper;
import com.lazy.examsystem.space.persistence.RetirementMapper;
import java.time.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;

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
            var current = db.eligible(org, id);
            if (current == null) return;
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
