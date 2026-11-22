package com.lazy.examsystem.exam;

import com.lazy.examsystem.common.PeopleSelector.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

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
      LocalDateTime updatedAt) {}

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
      LocalDateTime publishedAt) {}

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
      String participation) {}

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
