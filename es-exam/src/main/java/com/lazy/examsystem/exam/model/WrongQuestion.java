package com.lazy.examsystem.exam.model;

import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.exam.model.AttemptModel.Answer;
import com.lazy.examsystem.paper.model.PaperSnapshotModel;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** 错题按本人答卷与题位记录。同题的多次作答各自保留。 */
public final class WrongQuestion {
  private WrongQuestion() {}

  public enum Source { LEARNING, QUIZ, EXAM }

  public record QuestionRef(String questionId, String versionId, String spaceId, String refId, boolean matchesAttempt) {
    public static QuestionRef from(PaperSnapshotModel.Item item) {
      var source = item.source();
      return new QuestionRef(source.questionId(), source.versionId(), source.spaceId(), source.refId(),
          !item.locallyEdited());
    }
  }

  public record Score(BigDecimal earned, BigDecimal maximum) {}
  public record Captured(String attemptId, Score score, boolean answerAvailable, Answer answer, QuestionRef reference) {}

  public record Summary(
      String id, Source source, String position, BigDecimal earnedScore, BigDecimal maxScore,
      String note, long revision, LocalDateTime createdAt) {}

  public record Detail(Summary record, boolean answerAvailable, Answer answer, QuestionRef reference) {}

  /** 统计已经评分的部分，部分得分也可标记。待评分项不计为失分。 */
  public static Score scoredWrong(List<Score> parts) {
    require(parts.stream().anyMatch(p -> p.earned() != null && p.earned().compareTo(p.maximum()) < 0),
        409, "此题尚无已确认的失分");
    var scored = parts.stream().filter(p -> p.earned() != null).toList();
    return new Score(scored.stream().map(Score::earned).reduce(BigDecimal.ZERO, BigDecimal::add),
        scored.stream().map(Score::maximum).reduce(BigDecimal.ZERO, BigDecimal::add));
  }
}
