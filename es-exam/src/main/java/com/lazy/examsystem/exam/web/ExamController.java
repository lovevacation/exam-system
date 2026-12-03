package com.lazy.examsystem.exam.web;

import com.lazy.examsystem.exam.model.ExamModel.*;
import com.lazy.examsystem.exam.service.ExamService;
import com.lazy.examsystem.paper.model.PaperSnapshotModel;
import com.lazy.examsystem.question.model.QuestionContent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.List;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

/** 提供场次配置、发布和考生名单的 HTTP 入口。 */
@RestController
@RequestMapping("/api/organizations/{org}/exams")
public class ExamController {
  private final ExamService service;

  public ExamController(ExamService service) {
    this.service = service;
  }

  public record Create(@NotBlank String contextId, @NotNull Config config) {}

  public record Edit(@NotNull @Min(0) Long revision, @NotNull Config config) {}

  public record Revision(@NotNull @Min(0) Long revision) {}

  public record Publish(
      @NotNull @Min(0) Long revision,
      @NotBlank @Size(min = 64, max = 64) String expectedRosterDigest) {}

  public record Reason(@NotNull @Min(0) Long revision, @NotBlank @Size(max = 2000) String reason) {}

  @PostMapping
  View create(
      Principal p,
      @PathVariable String org,
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody Create in) {
    return service.create(org, p.getName(), in.contextId(), in.config(), key);
  }

  @GetMapping("/contexts")
  List<ContextChoice> contexts(Principal p, @PathVariable String org) {
    return service.contexts(org, p.getName());
  }

  @GetMapping
  Page<Summary> list(
      Principal p,
      @PathVariable String org,
      @RequestParam(required = false) String contextId,
      @RequestParam(defaultValue = "false") boolean archived,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.list(org, p.getName(), contextId, archived, after, limit);
  }

  @GetMapping("/mine")
  Page<Entry> mine(
      Principal p,
      @PathVariable String org,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.mine(org, p.getName(), after, limit);
  }

  @GetMapping("/contexts/{context}/people-coordinates")
  Page<CoordinateChoice> coordinates(
      Principal p,
      @PathVariable String org,
      @PathVariable String context,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.coordinateChoices(org, p.getName(), context, after, limit);
  }

  @GetMapping("/contexts/{context}/snapshots")
  Page<SnapshotChoice> snapshots(
      Principal p,
      @PathVariable String org,
      @PathVariable String context,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.snapshotChoices(org, p.getName(), context, after, limit);
  }

  @GetMapping("/contexts/{context}/snapshots/{snapshot}")
  PaperSnapshotModel.View snapshot(
      Principal p,
      @PathVariable String org,
      @PathVariable String context,
      @PathVariable String snapshot) {
    return service.snapshotChoice(org, p.getName(), context, snapshot);
  }

  @GetMapping("/contexts/{context}/takeovers")
  Page<Summary> takeovers(
      Principal p,
      @PathVariable String org,
      @PathVariable String context,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.takeoverChoices(org, p.getName(), context, after, limit);
  }

  @GetMapping("/{exam}")
  View read(Principal p, @PathVariable String org, @PathVariable String exam) {
    return service.read(org, p.getName(), exam);
  }

  @PutMapping("/{exam}")
  View edit(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @Valid @RequestBody Edit in) {
    return service.configure(org, p.getName(), exam, in.revision(), in.config());
  }

  @DeleteMapping("/{exam}")
  void discard(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @RequestParam long revision) {
    service.discard(org, p.getName(), exam, revision);
  }

  @PostMapping("/{exam}/candidate-preview")
  Preview preview(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @Valid @RequestBody Revision in) {
    return service.preview(org, p.getName(), exam, in.revision());
  }

  @PostMapping("/{exam}/publish")
  View publish(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @Valid @RequestBody Publish in) {
    return service.publish(org, p.getName(), exam, in.revision(), in.expectedRosterDigest());
  }

  @GetMapping("/{exam}/candidates")
  Page<CandidateView> candidates(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.candidates(org, p.getName(), exam, after, limit);
  }

  @PostMapping("/{exam}/takeover")
  View takeover(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @Valid @RequestBody Reason in) {
    return service.takeover(org, p.getName(), exam, in.revision(), in.reason());
  }

  @PostMapping("/{exam}/cancel")
  View cancel(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @Valid @RequestBody Reason in) {
    return service.cancel(org, p.getName(), exam, in.revision(), in.reason());
  }

  @PostMapping("/{exam}/invalidate")
  View invalidate(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @Valid @RequestBody Reason in) {
    return service.invalidate(org, p.getName(), exam, in.revision(), in.reason());
  }

  @GetMapping("/{exam}/my-entry")
  Entry entry(Principal p, @PathVariable String org, @PathVariable String exam) {
    return service.myEntry(org, p.getName(), exam);
  }

  @GetMapping("/{exam}/paper")
  PaperSnapshotModel.View paper(Principal p, @PathVariable String org, @PathVariable String exam) {
    return service.paper(org, p.getName(), exam);
  }

  @GetMapping("/{exam}/paper/items/{position}/reference-answer")
  QuestionContent answer(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @PathVariable String position) {
    return service.answer(org, p.getName(), exam, position);
  }

  @GetMapping("/{exam}/paper/items/{position}/attachments/{file}")
  ResponseEntity<byte[]> file(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @PathVariable String position,
      @PathVariable String file,
      @RequestParam(defaultValue = "false") boolean answer) {
    var a = service.file(org, p.getName(), exam, position, file, answer);
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(a.mimeType()))
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .header("X-Content-Type-Options", "nosniff")
        .body(a.fileData());
  }
}
