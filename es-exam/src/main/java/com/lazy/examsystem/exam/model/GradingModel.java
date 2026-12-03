package com.lazy.examsystem.exam.model;

import com.lazy.examsystem.question.model.QuestionContent;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

/** 定义阅卷任务、修订、成绩和发布状态的数据模型。 */
public final class GradingModel {
  private GradingModel() {}

  public record Item(
      String position,
      String leafKey,
      String questionType,
      String sourceQuestionId,
      String sourceVersionId,
      String sourceSpaceId,
      String sourceRefId,
      BigDecimal maxScore,
      BigDecimal earnedScore,
      String mark,
      String comment) {}

  public record Row(
      String id,
      String orgId,
      String examId,
      String candidateId,
      String ownerMemberId,
      String attemptId,
      String snapshotId,
      String examTitle,
      String outcome,
      String gradingState,
      BigDecimal maxScore,
      BigDecimal partialScore,
      BigDecimal totalScore,
      String itemsJson,
      long revision,
      long assignmentRevision,
      String activeTaskId,
      boolean corrected,
      LocalDateTime finalizedAt,
      LocalDateTime createdAt,
      LocalDateTime updatedAt,
      Long scoredAttemptRevision) {}

  public record View(
      String id,
      String examId,
      String candidateId,
      String ownerMemberId,
      String candidateName,
      String activeGraderName,
      String examTitle,
      String outcome,
      String gradingState,
      BigDecimal maxScore,
      BigDecimal partialScore,
      BigDecimal totalScore,
      List<Item> items,
      long revision,
      long assignmentRevision,
      String activeTaskId,
      boolean corrected) {}

  public record Task(
      String id,
      String orgId,
      String examId,
      String resultId,
      String graderMemberId,
      String kind,
      String state,
      long assignmentRevision,
      long openedResultRevision,
      String reason,
      String completionHash,
      LocalDateTime createdAt,
      LocalDateTime completedAt) {}

  public record TaskView(
      String id,
      String examId,
      String resultId,
      String kind,
      String state,
      long assignmentRevision,
      String graderMemberId,
      String examTitle) {}

  public record Assign(
      String resultId,
      long resultRevision,
      long assignmentRevision,
      String graderMemberId,
      String kind,
      String reason) {}

  public record Score(String position, String leafKey, BigDecimal earnedScore, String comment) {}

  public record Update(
      long assignmentRevision, long resultRevision, List<Score> scores, String reason) {}

  public record Record(
      String id,
      String examId,
      String resultId,
      String taskId,
      String graderMemberId,
      long submittedResultRevision,
      String kind,
      LocalDateTime completedAt,
      String examTitle) {}

  public record Change(
      String id,
      String resultId,
      String taskId,
      String position,
      String leafKey,
      BigDecimal oldScore,
      BigDecimal newScore,
      String oldComment,
      String newComment,
      String reason,
      long resultRevision,
      LocalDateTime createdAt) {}

  public record Work(
      TaskView task,
      View result,
      Map<String, AttemptModel.Answer> answers,
      Map<String, QuestionContent> references,
      String assignmentReason) {}

  public record ArchivedRoster(
      String id, String orgId, String examId, String spaceId, long examRevision, String title) {}

  public record Policy(String mode, long revision) {}

  public record PersonalResult(
      String id,
      String examId,
      String examTitle,
      String outcome,
      String gradingState,
      BigDecimal maxScore,
      BigDecimal totalScore,
      List<Item> items,
      long revision,
      boolean corrected) {}

  public record Personal(
      PersonalResult result,
      String access,
      Map<String, AttemptModel.Answer> answers,
      List<AttemptModel.Item> questions) {}
}
