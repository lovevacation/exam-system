package com.lazy.examsystem.exam.web;

import com.lazy.examsystem.exam.model.ExamModel.Page;
import com.lazy.examsystem.exam.model.WrongQuestion.*;
import com.lazy.examsystem.exam.service.LearningService.Session;
import com.lazy.examsystem.exam.service.WrongQuestionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 个人错题的标记、回看和备注。 */
@RestController
@RequestMapping("/api/organizations/{org}/learning/wrong-questions")
public class WrongQuestionController {
  private final WrongQuestionService service;

  public WrongQuestionController(WrongQuestionService service) {
    this.service = service;
  }

  public record Mark(@NotNull Source source, @NotBlank @Size(max = 36) String activityId,
      @Size(max = 36) String attemptId, @NotBlank @Size(max = 200) String position) {}

  public record Note(@NotNull @Min(0) Long revision, @NotNull @Size(max = 2000) String note) {}

  @PostMapping
  Summary mark(Principal principal, @PathVariable String org, @Valid @RequestBody Mark request) {
    return service.mark(org, principal.getName(), request.source(), request.activityId(),
        request.attemptId(), request.position());
  }

  public record Retry(@Size(max = 40) String selectionStrategy) {}

  @PostMapping("/{record}/retry")
  ResponseEntity<Session> retry(Principal principal, @PathVariable String org, @PathVariable String record,
      @Valid @RequestBody Retry request) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore())
        .body(service.retry(org, principal.getName(), record, request.selectionStrategy()));
  }

  @GetMapping
  ResponseEntity<Page<Summary>> list(Principal principal, @PathVariable String org,
      @RequestParam(defaultValue = "") String after, @RequestParam(defaultValue = "20") int limit) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore())
        .body(service.list(org, principal.getName(), after, limit));
  }

  @GetMapping("/{record}")
  ResponseEntity<Detail> detail(Principal principal, @PathVariable String org, @PathVariable String record) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore())
        .body(service.detail(org, principal.getName(), record));
  }

  @PatchMapping("/{record}/note")
  Summary note(Principal principal, @PathVariable String org, @PathVariable String record,
      @Valid @RequestBody Note request) {
    return service.note(org, principal.getName(), record, request.revision(), request.note());
  }

  @DeleteMapping("/{record}")
  ResponseEntity<Void> delete(Principal principal, @PathVariable String org, @PathVariable String record) {
    service.delete(org, principal.getName(), record);
    return ResponseEntity.noContent().build();
  }
}
