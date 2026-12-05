package com.lazy.examsystem.paper.model;

import com.lazy.examsystem.exam.selection.QuestionSelection;
import com.lazy.examsystem.question.model.QuestionContent.*;
import java.math.BigDecimal;
import java.util.*;

/** 定义组卷草稿、题槽、规则和预览数据。 */
public final class PaperModel {
  private PaperModel() {}

  public enum FillMode {
    EMPTY,
    REPLACE_UNLOCKED
  }

  public enum Origin {
    MANUAL,
    RANDOM
  }

  public record Source(String spaceId, String directoryId, BigDecimal weight) {
    public Source {
      if (weight == null) weight = BigDecimal.ONE;
    }
  }

  public record Group(
      String id,
      Type type,
      int count,
      BigDecimal maxScore,
      Map<String, BigDecimal> detailScores,
      List<String> tags,
      Difficulty difficulty,
      List<Source> sources) {}

  public record Section(String id, String title, List<Group> groups) {}

  public record Structure(List<Source> sources, List<Section> sections) {}

  public record Position(String key, String sectionId, Group group) {}

  public record Selection(
      String questionId,
      String versionId,
      String spaceId,
      String refId,
      Origin origin,
      boolean locked,
      BigDecimal sourceWeight,
      Map<String, BigDecimal> gradingPoints,
      String contentSnapshotId) {
    public Selection(
        String questionId,
        String versionId,
        String spaceId,
        String refId,
        Origin origin,
        boolean locked,
        BigDecimal sourceWeight,
        Map<String, BigDecimal> gradingPoints) {
      this(
          questionId, versionId, spaceId, refId, origin, locked, sourceWeight, gradingPoints, null);
    }
  }

  public record Candidate(
      String questionId,
      String versionId,
      String spaceId,
      String refId,
      Type type,
      List<String> tags,
      Difficulty difficulty,
      BigDecimal weight) {}

  public record Pick(String position, Selection selection) {}

  public record Generation(long seed, FillMode mode, String poolDigest, List<Pick> picks, String selectionStrategy) {
    public Generation {
      if (selectionStrategy == null) selectionStrategy = QuestionSelection.WEIGHTED_MATCHING;
    }
  }

  public record Preview(
      long seed,
      String poolDigest,
      boolean feasible,
      int pendingCount,
      int uniqueCandidates,
      Map<String, Integer> candidateCounts,
      List<String> unfilledPositions) {}

  public static <T> List<T> list(List<T> values) {
    return values == null ? List.of() : values;
  }
}
