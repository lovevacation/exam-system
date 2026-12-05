package com.lazy.examsystem;

import com.lazy.examsystem.exam.selection.QuestionSelection;
import com.lazy.examsystem.exam.selection.QuestionSelection.Candidate;
import com.lazy.examsystem.exam.selection.QuestionSelection.LearningInput;
import com.lazy.examsystem.exam.selection.QuestionSelection.LearningPool;
import com.lazy.examsystem.exam.service.LearningService.Pick;
import com.lazy.examsystem.paper.domain.WeightedMatcher;
import com.lazy.examsystem.paper.model.PaperSnapshotModel.Item;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** 验证注册额外的业务策略后，不用修改生产服务即可发现和执行。 */
@TestConfiguration
class ExtraQuestionStrategies {
  static final String ID = "TEST_SELECTION";
  static final String WRONG_ID = "TEST_WRONG_SELECTION";

  @Bean
  QuestionSelection.Paper extraPaper() {
    return new QuestionSelection.Paper() {
      @Override public String id() { return ID; }
      @Override public String label() { return "测试组卷"; }
      @Override public WeightedMatcher.Result select(Map<String, List<WeightedMatcher.Edge>> pool, long seed) {
        return WeightedMatcher.solve(pool, 77);
      }
    };
  }

  @Bean
  QuestionSelection.Quiz extraQuiz() {
    return new QuestionSelection.Quiz() {
      @Override public String id() { return ID; }
      @Override public String label() { return "测试课堂小测"; }
      @Override public List<String> select(List<Item> candidates, int count) {
        return candidates.stream().limit(count).map(Item::position).toList();
      }
    };
  }

  @Bean
  QuestionSelection.Learning extraLearning() {
    return new QuestionSelection.Learning() {
      @Override public String id() { return ID; }
      @Override public String label() { return "测试自测"; }
      @Override public LearningPool pool() { return LearningPool.MANUAL; }
      @Override public List<Pick> select(LearningInput input) {
        return input.manual().stream().limit(1).map(Candidate::pick).toList();
      }
    };
  }

  @Bean
  QuestionSelection.Learning extraRetry() {
    return new QuestionSelection.Learning() {
      @Override public String id() { return WRONG_ID; }
      @Override public String label() { return "测试重练"; }
      @Override public LearningPool pool() { return LearningPool.WRONG_QUESTIONS; }
      @Override public List<Pick> select(LearningInput input) {
        var original = input.wrong().getFirst().pick();
        return List.of(new Pick(original.spaceId(), original.refId(), original.versionId(), BigDecimal.TEN));
      }
    };
  }
}
