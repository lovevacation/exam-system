package com.lazy.examsystem.exam.model;

import com.lazy.examsystem.common.permission.PeopleSelector.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** 定义场次发布、候选人名单和冻结快照关系。 */
public final class ExamModel {
  private ExamModel() {}

  public record Config(
      String title,
      String snapshotId,
      LocalDateTime startAt,
      LocalDateTime endAt,
      int durationMinutes,
      List<Coordinate> selectors) {}

  public record Row(
      String id,
      String orgId,
      String contextId,
      String ownerMemberId,
      String title,
      String state,
      String snapshotId,
      LocalDateTime startAt,
      LocalDateTime endAt,
      int durationMinutes,
      String selectorsJson,
      long revision,
      String rosterDigest,
      String cancellationReason,
      LocalDateTime publishedAt,
      LocalDateTime createdAt,
      LocalDateTime updatedAt,
      String invalidationReason) {
    public String state() {
      return invalidationReason == null ? state : "INVALIDATED";
    }

    /** 已发布考试即使事后作废，也按原截止时间保留结算记录。 */
    public boolean usesPublishedSettlement() {
      return state.equals("PUBLISHED");
    }

    public boolean hasCandidateEntries() {
      return usesPublishedSettlement() || state.equals("CANCELLED");
    }

    public boolean personalResultsOpenAt(LocalDateTime time, String mode) {
      return state().equals("PUBLISHED") && !time.isBefore(endAt)
          && ("SCORE".equals(mode) || "DETAILS".equals(mode));
    }
  }

  public record View(
      String id,
      String contextId,
      String ownerMemberId,
      String title,
      String state,
      String phase,
      String snapshotId,
      LocalDateTime startAt,
      LocalDateTime endAt,
      int durationMinutes,
      List<Coordinate> selectors,
      long revision,
      long candidateCount,
      String cancellationReason,
      LocalDateTime publishedAt,
      String invalidationReason) {}

  public record Preview(long revision, String digest, int count, List<Person> candidates) {}

  public record Candidate(
      String id,
      String examId,
      String memberId,
      String memberName,
      String snapshotId,
      String participation,
      String sourcesJson) {}

  public record CandidateView(
      String id,
      String memberId,
      String memberName,
      String snapshotId,
      String participation,
      List<Coordinate> sources) {}

  public enum ResultAvailability { NOT_OPEN, PENDING, AVAILABLE }

  public record Entry(
      String id,
      String contextId,
      String title,
      String state,
      String phase,
      LocalDateTime startAt,
      LocalDateTime endAt,
      int durationMinutes,
      String candidateId,
      String participation,
      ResultAvailability resultAvailability) {}

  public record Summary(
      String id,
      String contextId,
      String title,
      String state,
      long revision,
      LocalDateTime startAt,
      LocalDateTime endAt) {}

  public record ContextChoice(String id, String name, List<String> path) {}

  public record CoordinateChoice(
      String nodeId,
      String nodeName,
      String roleId,
      String roleName,
      String parentRoleId,
      List<String> nodePath) {}

  public record SnapshotChoice(
      String id, String paperId, int snapshotNo, String title, BigDecimal maxScore) {}

  public record Receipt(String requestHash, String examId) {}

  public record Page<T>(List<T> items, String nextCursor) {}
}
