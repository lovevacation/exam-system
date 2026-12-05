package com.lazy.examsystem.exam.selection;

import static com.lazy.examsystem.common.DomainException.require;
import static com.lazy.examsystem.exam.selection.QuestionSelection.*;

import com.lazy.examsystem.exam.service.LearningService.Pick;
import com.lazy.examsystem.paper.domain.WeightedMatcher;
import com.lazy.examsystem.paper.model.PaperSnapshotModel.Item;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** 各业务的默认取题方式。新增实现可以作为独立 Spring Bean 加入。 */
public final class DefaultSelectionStrategies {
  private DefaultSelectionStrategies() {}

  @Component
  public static class WeightedPaper implements Paper {
    @Override public String id() { return WEIGHTED_MATCHING; }
    @Override public String label() { return "加权随机匹配"; }

    @Override
    public WeightedMatcher.Result select(Map<String, List<WeightedMatcher.Edge>> candidates, long seed) {
      return WeightedMatcher.solve(candidates, seed);
    }
  }

  @Component
  public static class RandomQuiz implements Quiz {
    private final SecureRandom random = new SecureRandom();

    @Override public String id() { return UNIFORM_RANDOM; }
    @Override public String label() { return "均匀随机抽题"; }

    @Override
    public List<String> select(List<Item> candidates, int count) {
      var positions = new ArrayList<>(candidates.stream().map(Item::position).toList());
      Collections.shuffle(positions, random);
      return List.copyOf(positions.subList(0, count));
    }
  }

  @Component
  public static class ManualLearning implements Learning {
    @Override public String id() { return MANUAL; }
    @Override public String label() { return "按手选题目"; }
    @Override public LearningPool pool() { return LearningPool.MANUAL; }

    @Override
    public List<Pick> select(LearningInput input) {
      return input.manual().stream().map(Candidate::pick).toList();
    }
  }

  @Component
  public static class OriginalWrongQuestions implements Learning {
    @Override public String id() { return ORIGINAL_VERSION; }
    @Override public String label() { return "从错题本选题"; }
    @Override public LearningPool pool() { return LearningPool.WRONG_QUESTIONS; }

    @Override
    public List<Pick> select(LearningInput input) {
      return List.copyOf(distinct(input.wrong()).values());
    }
  }

  @Component
  public static class WrongQuestionRatio implements Learning {
    private final SecureRandom random = new SecureRandom();

    @Override public String id() { return WRONG_QUESTION_RATIO; }
    @Override public String label() { return "按比例混抽错题"; }
    @Override public LearningPool pool() { return LearningPool.MIXED; }

    @Override
    public List<Pick> select(LearningInput input) {
      Integer count = input.questionCount();
      Integer percent = input.wrongPercent();
      require(count != null && count >= 1 && count <= 50
          && percent != null && percent >= 0 && percent <= 100, 400, "题量或错题比例不合法");
      int wrongCount = (count * percent + 50) / 100;
      int manualCount = count - wrongCount;

      var wrong = distinct(input.wrong());
      var manual = distinct(input.manual());
      manual.keySet().removeAll(wrong.keySet());
      require(wrong.size() >= wrongCount && manual.size() >= manualCount, 422,
          "候选题不足，按当前比例需 " + wrongCount + " 道错题和 " + manualCount + " 道自选题");

      var wrongPicks = new ArrayList<>(wrong.values());
      var manualPicks = new ArrayList<>(manual.values());
      Collections.shuffle(wrongPicks, random);
      Collections.shuffle(manualPicks, random);
      var selected = new ArrayList<>(wrongPicks.subList(0, wrongCount));
      selected.addAll(manualPicks.subList(0, manualCount));
      Collections.shuffle(selected, random);
      return List.copyOf(selected);
    }
  }

  private static Map<String, Pick> distinct(List<Candidate> candidates) {
    var picks = new LinkedHashMap<String, Pick>();
    for (var candidate : candidates) picks.putIfAbsent(candidate.questionId(), candidate.pick());
    return picks;
  }
}
