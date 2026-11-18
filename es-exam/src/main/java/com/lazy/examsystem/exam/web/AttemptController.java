package com.lazy.examsystem.exam.web;

import com.lazy.examsystem.exam.*;
import com.lazy.examsystem.exam.AttemptModel.*;
import com.lazy.examsystem.exam.service.AttemptService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.Map;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/organizations/{org}/exams/{exam}/attempt")
public class AttemptController {
  private final AttemptService service;

  public AttemptController(AttemptService service) {
    this.service = service;
  }

  public record Answers(@NotNull @Min(0) Long revision, @NotNull Map<String, Answer> answers) {}

  @PostMapping("/start")
  Session start(Principal p, @PathVariable String org, @PathVariable String exam) {
    return service.start(org, p.getName(), exam);
  }

  @GetMapping
  Session current(Principal p, @PathVariable String org, @PathVariable String exam) {
    return service.current(org, p.getName(), exam);
  }

  @PutMapping("/answers")
  Outcome save(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @Valid @RequestBody Answers in) {
    return service.save(org, p.getName(), exam, in.revision(), in.answers());
  }

  @PostMapping("/submit")
  Outcome submit(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @Valid @RequestBody Answers in) {
    return service.submit(org, p.getName(), exam, in.revision(), in.answers());
  }

  @GetMapping("/paper")
  Paper paper(Principal p, @PathVariable String org, @PathVariable String exam) {
    return service.paper(org, p.getName(), exam);
  }

  @GetMapping("/paper/items/{position}/attachments/{file}")
  ResponseEntity<byte[]> file(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @PathVariable String position,
      @PathVariable String file) {
    var a = service.file(org, p.getName(), exam, position, file);
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(a.mimeType()))
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .header("X-Content-Type-Options", "nosniff")
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment()
                .filename(a.fileName(), java.nio.charset.StandardCharsets.UTF_8)
                .build()
                .toString())
        .body(a.fileData());
  }
}
