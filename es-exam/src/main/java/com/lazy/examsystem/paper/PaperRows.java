package com.lazy.examsystem.paper;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class PaperRows {
  private PaperRows() {}

  public record Paper(
      String id,
      String orgId,
      String ownerMemberId,
      String title,
      String state,
      long revision,
      String structureJson,
      String selectionsJson,
      String generationJson,
      BigDecimal maxScore,
      LocalDateTime createdAt,
      LocalDateTime updatedAt,
      String latestSnapshotId) {}

  public record Summary(
      String id,
      String title,
      String state,
      long revision,
      BigDecimal maxScore,
      LocalDateTime updatedAt) {}

  public record Receipt(String requestHash, String paperId) {}
}
