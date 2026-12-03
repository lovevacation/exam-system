package com.lazy.examsystem.paper.model;

import com.lazy.examsystem.paper.model.PaperModel.*;
import com.lazy.examsystem.question.model.QuestionContent;
import com.lazy.examsystem.question.model.QuestionContent.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

/** 定义冻结卷面，以及供作答和评分分别读取的数据投影。 */
public final class PaperSnapshotModel {
  private PaperSnapshotModel() {}

  public record Item(
      String position, Selection source, PublicContent content, boolean locallyEdited) {}

  public record Body(String title, Structure structure, List<Item> items) {
    public Map<String, Selection> selections() {
      Map<String, Selection> selected = new LinkedHashMap<>();
      for (Item item : items) selected.put(item.position(), item.source());
      return selected;
    }
  }

  public record Row(
      String id,
      String orgId,
      String paperId,
      int snapshotNo,
      long fromRevision,
      int schemaVersion,
      String title,
      BigDecimal maxScore,
      String bodyJson,
      String answersJson,
      String contentHash,
      String submissionHash,
      LocalDateTime createdAt) {}

  public record PublicRow(
      String id,
      String paperId,
      int snapshotNo,
      long fromRevision,
      String title,
      BigDecimal maxScore,
      String bodyJson,
      LocalDateTime createdAt) {}

  public record Info(
      String id,
      int snapshotNo,
      long fromRevision,
      String title,
      BigDecimal maxScore,
      LocalDateTime createdAt) {}

  public record View(
      String id,
      String paperId,
      int snapshotNo,
      long fromRevision,
      String title,
      BigDecimal maxScore,
      Body body,
      LocalDateTime createdAt) {}

  public record SubmittedItem(
      String position,
      String questionId,
      String versionId,
      String spaceId,
      String refId,
      QuestionContent content) {}

  public record EditorDraft(long revision, Submission snapshot) {}

  public record Submission(String title, Structure structure, List<SubmittedItem> items) {}
}
