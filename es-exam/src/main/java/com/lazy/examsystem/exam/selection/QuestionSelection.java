package com.lazy.examsystem.exam.selection;

import com.lazy.examsystem.common.DomainException;
import com.lazy.examsystem.exam.service.LearningService.Pick;
import com.lazy.examsystem.paper.domain.WeightedMatcher;
import com.lazy.examsystem.paper.model.PaperSnapshotModel.Item;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** 按业务登记选题策略。策略选择候选，权限、版本和落库规则由业务服务校验。 */
@Component
public class QuestionSelection {
  public static final String WEIGHTED_MATCHING = "WEIGHTED_MATCHING";
  public static final String UNIFORM_RANDOM = "UNIFORM_RANDOM";
  public static final String MANUAL = "MANUAL";
  public static final String ORIGINAL_VERSION = "ORIGINAL_VERSION";
  public static final String WRONG_QUESTION_RATIO = "WRONG_QUESTION_RATIO";

  public enum LearningPool { MANUAL, WRONG_QUESTIONS, MIXED }

  public record Option(String id, String label) {}
  public record LearningOption(String id, String label, LearningPool pool) {}
  public record Options(List<Option> paper, List<Option> quiz, List<LearningOption> learning) {}

  public record Candidate(String questionId, Pick pick) {}
  public record LearningInput(String org, String actor, List<Candidate> manual, List<Candidate> wrong,
      Integer questionCount, Integer wrongPercent) {}

  public interface Strategy {
    String id();
    String label();
  }

  public interface Paper extends Strategy {
    WeightedMatcher.Result select(Map<String, List<WeightedMatcher.Edge>> candidates, long seed);
  }

  public interface Quiz extends Strategy {
    List<String> select(List<Item> candidates, int count);
  }

  public interface Learning extends Strategy {
    LearningPool pool();
    List<Pick> select(LearningInput input);
  }

  private record Registry<T extends Strategy>(String defaultId, Map<String, T> strategies) {
    private Registry(String defaultId, List<T> configured) {
      this(defaultId, indexed(defaultId, configured));
    }

    private static <T extends Strategy> Map<String, T> indexed(String defaultId, List<T> configured) {
      var byId = new HashMap<String, T>();
      for (var strategy : configured) {
        String id = strategy.id();
        if (id == null || !id.matches("[A-Z][A-Z0-9_]{0,39}") || byId.putIfAbsent(id, strategy) != null)
          throw new IllegalStateException("Invalid or duplicate question selection strategy: " + id);
      }
      if (!byId.containsKey(defaultId))
        throw new IllegalStateException("Missing default question selection strategy: " + defaultId);
      return Map.copyOf(byId);
    }

    T resolve(String id) {
      var strategy = strategies.get(id == null ? defaultId : id);
      if (strategy == null) throw new DomainException(400, "当前业务不支持所选选题策略");
      return strategy;
    }

    List<T> ordered() {
      return strategies.values().stream()
          .sorted(Comparator.comparing((T strategy) -> !strategy.id().equals(defaultId))
              .thenComparing(Strategy::id))
          .toList();
    }

    List<Option> options() {
      return ordered().stream().map(strategy -> new Option(strategy.id(), strategy.label())).toList();
    }
  }

  private final Registry<Paper> paper;
  private final Registry<Quiz> quiz;
  private final Registry<Learning> learning;

  public QuestionSelection(List<Paper> paper, List<Quiz> quiz, List<Learning> learning) {
    this.paper = new Registry<>(WEIGHTED_MATCHING, paper);
    this.quiz = new Registry<>(UNIFORM_RANDOM, quiz);
    this.learning = new Registry<>(MANUAL, learning);
  }

  public Options options() {
    return new Options(paper.options(), quiz.options(), learning.ordered().stream()
        .map(strategy -> new LearningOption(strategy.id(), strategy.label(), strategy.pool())).toList());
  }

  public Paper paper(String id) { return paper.resolve(id); }
  public Quiz quiz(String id) { return quiz.resolve(id); }
  public Learning learning(String id) { return learning.resolve(id); }
}
