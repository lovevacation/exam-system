package com.lazy.examsystem.question.persistence;

import java.time.LocalDateTime;

/** 题库版本、草稿、附件等查询的数据库投影。 */
public final class QuestionRows {
  private QuestionRows() {}

  public record Head(
      String id,
      String orgId,
      String state,
      long revision,
      String latestVersionId,
      String activeDraftId) {}

  public record Draft(
      String id,
      String orgId,
      String questionId,
      String editorMemberId,
      String targetSpaceId,
      String targetDirectoryId,
      String sourceRefId,
      String baseVersionId,
      long baseQuestionRevision,
      long revision,
      String state,
      String contentJson,
      String completedVersionId,
      Long completionRevision,
      String completedRefId) {}

  public record Version(
      String id,
      String orgId,
      String questionId,
      int versionNo,
      String type,
      String title,
      String tagsJson,
      String difficulty,
      String bodyJson,
      String answersJson,
      String contentHash,
      LocalDateTime createdAt) {}

  public record Attachment(
      String id,
      String orgId,
      String uploadedBy,
      String fileName,
      String mimeType,
      long byteSize,
      String sha256,
      byte[] fileData) {}

  public record AttachmentMeta(
      String id, String fileName, String mimeType, long byteSize, String sha256) {}

  public record Link(String attachmentId, String purpose) {}

  public record DraftAttachment(
      String id, String fileName, String mimeType, long byteSize, String purpose) {}

  public record Receipt(String requestHash, String targetId) {}

  public record Summary(
      String questionId,
      String refId,
      String state,
      long questionRevision,
      String versionId,
      int versionNo,
      String type,
      String title,
      String tagsJson,
      String difficulty) {}
}
