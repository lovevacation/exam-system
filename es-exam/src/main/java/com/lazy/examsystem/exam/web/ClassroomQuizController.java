package com.lazy.examsystem.exam.web;

import com.lazy.examsystem.exam.model.AttemptModel.*;
import com.lazy.examsystem.exam.model.ExamModel.*;
import com.lazy.examsystem.exam.persistence.ClassroomQuizMapper.Quiz;
import com.lazy.examsystem.exam.service.ClassroomQuizService;
import com.lazy.examsystem.exam.service.ClassroomQuizService.*;
import com.lazy.examsystem.question.web.AttachmentResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 提供课堂小测配置、提交和成绩入口。 */
@RestController
@RequestMapping("/api/organizations/{org}/layer-tasks/quizzes")
public class ClassroomQuizController {
  public record Start(@Size(max = 36) String previousAttemptId) {}

  public record Answers(@NotNull @Min(0) Long revision, @NotNull Map<String, Answer> answers) {}

  public record Extend(
      @NotNull @Min(0) Long revision,
      @NotNull LocalDateTime closesAt,
      @NotBlank @Size(max = 2000) String reason) {}

  private final ClassroomQuizService service;

  public ClassroomQuizController(ClassroomQuizService service) {
    this.service = service;
  }

  @GetMapping("/contexts")
  List<ContextChoice> contexts(Principal p, @PathVariable String org) {
    return service.contexts(org, p.getName());
  }

  @GetMapping("/contexts/{context}/people-coordinates")
  Page<CoordinateChoice> coordinates(
      Principal p,
      @PathVariable String org,
      @PathVariable String context,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.coordinates(org, p.getName(), context, after, limit);
  }

  @GetMapping("/contexts/{context}/snapshots")
  Page<SnapshotChoice> snapshots(
      Principal p,
      @PathVariable String org,
      @PathVariable String context,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.snapshots(org, p.getName(), context, after, limit);
  }

  @PostMapping
  Quiz publish(
      Principal p,
      @PathVariable String org,
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody Publish request) {
    return service.publish(org, p.getName(), request, key);
  }

  @GetMapping
  Page<Quiz> assigned(
      Principal p,
      @PathVariable String org,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.assigned(org, p.getName(), after, limit);
  }

  @GetMapping("/mine")
  Page<StudentQuiz> myClassroomQuizzes(
      Principal p,
      @PathVariable String org,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.mine(org, p.getName(), after, limit);
  }

  @GetMapping("/{quiz}/participants")
  Page<Participant> participants(
      Principal p,
      @PathVariable String org,
      @PathVariable String quiz,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.roster(org, p.getName(), quiz, after, limit);
  }

  @PutMapping("/{quiz}/participants/{member}/deadline")
  Participant extend(
      Principal p,
      @PathVariable String org,
      @PathVariable String quiz,
      @PathVariable String member,
      @Valid @RequestBody Extend request) {
    return service.extend(
        org, p.getName(), quiz, member, request.revision(), request.closesAt(), request.reason());
  }

  @PostMapping("/{quiz}/attempts")
  Session start(
      Principal p,
      @PathVariable String org,
      @PathVariable String quiz,
      @Valid @RequestBody Start request) {
    return service.start(org, p.getName(), quiz, request.previousAttemptId());
  }

  @GetMapping("/{quiz}/attempts/{attempt}")
  Session current(
      Principal p,
      @PathVariable String org,
      @PathVariable String quiz,
      @PathVariable String attempt) {
    return service.current(org, p.getName(), quiz, attempt);
  }

  @GetMapping("/{quiz}/attempts/{attempt}/wrong-items")
  ResponseEntity<List<QuizMistake>> wrongItems(
      Principal p, @PathVariable String org, @PathVariable String quiz, @PathVariable String attempt) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore())
        .body(service.wrongItems(org, p.getName(), quiz, attempt));
  }

  @GetMapping("/{quiz}/attempts/{attempt}/paper")
  Paper paper(
      Principal p,
      @PathVariable String org,
      @PathVariable String quiz,
      @PathVariable String attempt) {
    return service.paper(org, p.getName(), quiz, attempt);
  }

  @GetMapping("/{quiz}/attempts/{attempt}/paper/items/{position}/attachments/{file}")
  ResponseEntity<byte[]> file(
      Principal p,
      @PathVariable String org,
      @PathVariable String quiz,
      @PathVariable String attempt,
      @PathVariable String position,
      @PathVariable String file) {
    return AttachmentResponse.download(
        service.file(org, p.getName(), quiz, attempt, position, file));
  }

  @PutMapping("/{quiz}/attempts/{attempt}/answers")
  Outcome save(
      Principal p,
      @PathVariable String org,
      @PathVariable String quiz,
      @PathVariable String attempt,
      @Valid @RequestBody Answers request) {
    return service.write(
        org, p.getName(), quiz, attempt, request.revision(), request.answers(), false);
  }

  @PostMapping("/{quiz}/attempts/{attempt}/submit")
  Outcome submit(
      Principal p,
      @PathVariable String org,
      @PathVariable String quiz,
      @PathVariable String attempt,
      @Valid @RequestBody Answers request) {
    return service.write(
        org, p.getName(), quiz, attempt, request.revision(), request.answers(), true);
  }
}
