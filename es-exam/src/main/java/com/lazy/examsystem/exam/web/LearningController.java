package com.lazy.examsystem.exam.web;

import com.lazy.examsystem.exam.model.AttemptModel.Answer;
import com.lazy.examsystem.exam.model.ExamModel.Page;
import com.lazy.examsystem.exam.model.LearningTest;
import com.lazy.examsystem.exam.selection.QuestionSelection;
import com.lazy.examsystem.exam.service.LearningService;
import com.lazy.examsystem.exam.service.LearningService.*;
import com.lazy.examsystem.question.model.QuestionContent.Answers;
import com.lazy.examsystem.question.service.QuestionService.VersionView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.*;
import org.springframework.web.bind.annotation.*;

/** 提供个人练习、反馈和成绩读取接口。 */
@RestController
@RequestMapping("/api/organizations/{org}/learning")
public class LearningController {
  private final LearningService service;

  public LearningController(LearningService service) {
    this.service = service;
  }

  public record Start(@Size(max = 50) List<Pick> items,
      @Size(max = 50) List<@NotBlank @Size(max = 36) String> wrongQuestionIds,
      @Size(max = 40) String selectionStrategy, @Min(1) @Max(50) Integer questionCount,
      @Min(0) @Max(100) Integer wrongPercent) {}

  public record Patch(@NotNull @Min(0) Long revision, @NotNull Map<String, Answer> answers) {}

  public record Submit(@NotNull @Min(0) Long revision) {}

  public record Self(@NotNull @Min(0) Long revision, @NotEmpty List<SelfScore> scores) {}

  @GetMapping("/selection-strategies")
  QuestionSelection.Options selectionStrategies(Principal p, @PathVariable String org) {
    return service.selectionStrategies(org, p.getName());
  }

  @PostMapping("/self-tests")
  Session start(Principal p, @PathVariable String org, @Valid @RequestBody Start in) {
    return service.start(org, p.getName(), in.items(), in.wrongQuestionIds(), in.selectionStrategy(),
        in.questionCount(), in.wrongPercent());
  }

  public record CreateTest(@NotBlank @Size(max = 200) String title,
      @NotNull @Valid LearningTest.Settings settings, @NotNull @Valid LearningTest.Selection selection) {}

  public record BeginTest(@Size(max = 36) String previousAttemptId) {}

  @PostMapping("/test-plans")
  LearningTest.Entry createTest(Principal p, @PathVariable String org, @Valid @RequestBody CreateTest in) {
    return service.createTest(org, p.getName(), in.title(), in.settings(), in.selection());
  }

  @GetMapping("/test-plans")
  Page<LearningTest.Entry> testPlans(Principal p, @PathVariable String org,
      @RequestParam(defaultValue = "") String after, @RequestParam(defaultValue = "20") int limit) {
    return service.tests(org, p.getName(), after, limit);
  }

  @PostMapping("/test-plans/{test}/attempts")
  View beginTest(Principal p, @PathVariable String org, @PathVariable String test,
      @Valid @RequestBody BeginTest in) {
    return service.openTest(org, p.getName(), test, in.previousAttemptId());
  }

  @PostMapping("/practice")
  Session practice(Principal p, @PathVariable String org, @RequestBody Pick item) {
    return service.practice(org, p.getName(), item);
  }

  @GetMapping("/records/{id}/items/{pos}/feedback/attachments/{file}")
  org.springframework.http.ResponseEntity<byte[]> feedbackFile(
      Principal p,
      @PathVariable String org,
      @PathVariable String id,
      @PathVariable String pos,
      @PathVariable String file) {
    return com.lazy.examsystem.question.web.AttachmentResponse.download(
        service.feedbackFile(org, p.getName(), id, pos, file));
  }

  @GetMapping("/sessions/{id}")
  Session session(Principal p, @PathVariable String org, @PathVariable String id) {
    return service.session(org, p.getName(), id);
  }

  @PatchMapping("/sessions/{id}/answers")
  View save(
      Principal p,
      @PathVariable String org,
      @PathVariable String id,
      @Valid @RequestBody Patch in) {
    return service.save(org, p.getName(), id, in.revision(), in.answers());
  }

  @PostMapping("/sessions/{id}/submit")
  View submit(
      Principal p,
      @PathVariable String org,
      @PathVariable String id,
      @Valid @RequestBody Submit in) {
    return service.submit(org, p.getName(), id, in.revision());
  }

  @PatchMapping("/records/{id}/self-scores")
  View self(
      Principal p, @PathVariable String org, @PathVariable String id, @Valid @RequestBody Self in) {
    return service.selfScore(org, p.getName(), id, in.revision(), in.scores());
  }

  @GetMapping("/records")
  List<View> records(
      Principal p,
      @PathVariable String org,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.list(org, p.getName(), after, limit);
  }

  @GetMapping("/records/{id}")
  View record(Principal p, @PathVariable String org, @PathVariable String id) {
    return service.record(org, p.getName(), id);
  }

  @GetMapping("/records/{id}/items/{pos}/feedback")
  Answers feedback(
      Principal p, @PathVariable String org, @PathVariable String id, @PathVariable String pos) {
    return service.feedback(org, p.getName(), id, pos);
  }

  @GetMapping("/records/{id}/items/{pos}/source")
  VersionView source(
      Principal p,
      @PathVariable String org,
      @PathVariable String id,
      @PathVariable String pos,
      @RequestParam(required = false) String space,
      @RequestParam(required = false) String ref) {
    return service.source(org, p.getName(), id, pos, space, ref);
  }

  @DeleteMapping("/records/{id}")
  void delete(Principal p, @PathVariable String org, @PathVariable String id) {
    service.delete(org, p.getName(), id);
  }
}
