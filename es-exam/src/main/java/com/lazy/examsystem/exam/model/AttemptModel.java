package com.lazy.examsystem.exam.model;

import com.lazy.examsystem.question.model.QuestionContent.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

/** 定义作答版本、交卷状态及考生可见的答卷投影。 */
public final class AttemptModel {
  private AttemptModel() {}

  public record Answer(
      String optionId,
      List<String> optionIds,
      Boolean value,
      Map<String, String> blanks,
      String text,
      List<String> order,
      List<Pair> pairs,
      Map<String, Answer> children) {}

  public record Row(
      String id,
      String orgId,
      String examId,
      String candidateId,
      String snapshotId,
      LocalDateTime startedAt,
      LocalDateTime deadlineAt,
      LocalDateTime submittedAt,
      String state,
      String answersJson,
      long revision,
      Long submittedFromRevision,
      String submissionHash,
      LocalDateTime updatedAt) {}

  public record View(
      String id,
      String snapshotId,
      LocalDateTime startedAt,
      LocalDateTime deadlineAt,
      LocalDateTime submittedAt,
      String state,
      long revision,
      Map<String, Answer> answers,
      boolean answersVisible) {}

  public record Session(
      String examId,
      String candidateId,
      String examState,
      String participation,
      LocalDateTime serverNow,
      View attempt,
      LocalDateTime finalSaveAt) {}

  public record Outcome(boolean accepted, String code, LocalDateTime serverNow, View attempt) {}

  public record Group(String id, Type type, int count, BigDecimal maxScore) {}

  public record Section(String id, String title, List<Group> groups) {}

  public record Item(
      String position, Map<String, BigDecimal> gradingPoints, PublicContent content) {}

  public record Paper(
      String snapshotId,
      String title,
      BigDecimal maxScore,
      List<Section> sections,
      List<Item> items) {}

  public record Due(String orgId, String examId, String memberId) {}
}
