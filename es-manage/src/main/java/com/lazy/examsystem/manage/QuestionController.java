package com.lazy.examsystem.manage;

import com.lazy.examsystem.question.*;
import com.lazy.examsystem.question.QuestionContent.*;
import com.lazy.examsystem.question.QuestionRows.*;
import com.lazy.examsystem.question.QuestionService.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.List;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/organizations/{org}")
public class QuestionController {
  private final QuestionService service;

  public QuestionController(QuestionService service) {
    this.service = service;
  }

  public record Create(@NotBlank String targetSpaceId, String directoryId, @NotNull Type type) {}

  public record Revision(@NotNull @Min(0) Long revision) {}

  public record Save(@NotNull @Min(0) Long revision, @NotNull QuestionContent content) {}

  public record Takeover(
      @NotNull @Min(0) Long revision,
      @NotBlank @Size(max = 1000) String reason,
      String replacementSpaceId,
      String replacementRefId) {}

  public record Target(
      @NotNull @Min(0) Long revision, @NotBlank String targetSpaceId, String directoryId) {}

  public record Copy(
      @NotBlank String sourceSpaceId,
      @NotBlank String sourceRefId,
      @NotBlank String versionId,
      @NotBlank String targetSpaceId,
      String directoryId) {}

  public record State(@NotNull @Min(0) Long revision, @NotBlank String state) {}

  @PostMapping("/question-drafts")
  DraftView create(
      Principal p,
      @PathVariable String org,
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody Create in) {
    return service.create(org, p.getName(), in.targetSpaceId(), in.directoryId(), in.type(), key);
  }

  @GetMapping("/question-drafts")
  Page<DraftView> drafts(
      Principal p,
      @PathVariable String org,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.drafts(org, p.getName(), after, limit);
  }

  @GetMapping("/question-drafts/{draft}")
  DraftView draft(Principal p, @PathVariable String org, @PathVariable String draft) {
    return service.draft(org, p.getName(), draft);
  }

  @PutMapping("/question-drafts/{draft}")
  DraftView save(
      Principal p,
      @PathVariable String org,
      @PathVariable String draft,
      @Valid @RequestBody Save in) {
    return service.save(org, p.getName(), draft, in.revision(), in.content());
  }

  @PostMapping("/question-drafts/{draft}/complete")
  Completed complete(
      Principal p,
      @PathVariable String org,
      @PathVariable String draft,
      @Valid @RequestBody Revision in) {
    return service.complete(org, p.getName(), draft, in.revision());
  }

  @PostMapping("/question-drafts/{draft}/takeover")
  DraftView takeover(
      Principal p,
      @PathVariable String org,
      @PathVariable String draft,
      @Valid @RequestBody Takeover in) {
    return service.takeover(
        org,
        p.getName(),
        draft,
        in.revision(),
        in.reason(),
        in.replacementSpaceId(),
        in.replacementRefId());
  }

  @PutMapping("/question-drafts/{draft}/target")
  DraftView target(
      Principal p,
      @PathVariable String org,
      @PathVariable String draft,
      @Valid @RequestBody Target in) {
    return service.retarget(
        org, p.getName(), draft, in.revision(), in.targetSpaceId(), in.directoryId());
  }

  @DeleteMapping("/question-drafts/{draft}")
  void discard(
      Principal p,
      @PathVariable String org,
      @PathVariable String draft,
      @RequestParam long revision) {
    service.discard(org, p.getName(), draft, revision);
  }

  @PostMapping("/question-drafts/copy")
  DraftView copy(
      Principal p,
      @PathVariable String org,
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody Copy in) {
    return service.copy(
        org,
        p.getName(),
        in.sourceSpaceId(),
        in.sourceRefId(),
        in.versionId(),
        in.targetSpaceId(),
        in.directoryId(),
        key);
  }

  @PostMapping("/spaces/{space}/questions/refs/{ref}/edit")
  DraftView edit(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @PathVariable String ref,
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody Revision in) {
    return service.edit(org, p.getName(), space, ref, in.revision(), key);
  }

  @PostMapping("/spaces/{space}/questions/refs/{ref}/state")
  void state(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @PathVariable String ref,
      @Valid @RequestBody State in) {
    service.state(org, p.getName(), space, ref, in.revision(), in.state());
  }

  @GetMapping("/questions")
  Page<BankItem> multiBank(
      Principal p,
      @PathVariable String org,
      @RequestParam List<String> spaceIds,
      @RequestParam(required = false) Type type,
      @RequestParam(required = false) String state,
      @RequestParam(required = false) Difficulty difficulty,
      @RequestParam(required = false) String tag,
      @RequestParam(required = false) String q,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.multiBank(
        org,
        p.getName(),
        spaceIds,
        new Filter(null, type, state, difficulty, tag, q, after, limit));
  }

  @GetMapping("/spaces/{space}/questions")
  Page<BankItem> bank(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @RequestParam(required = false) String directoryId,
      @RequestParam(required = false) Type type,
      @RequestParam(required = false) String state,
      @RequestParam(required = false) Difficulty difficulty,
      @RequestParam(required = false) String tag,
      @RequestParam(required = false) String q,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.bank(
        org,
        p.getName(),
        space,
        false,
        new Filter(directoryId, type, state, difficulty, tag, q, after, limit));
  }

  @GetMapping("/spaces/{space}/questions/refs/{ref}")
  VersionView read(
      Principal p, @PathVariable String org, @PathVariable String space, @PathVariable String ref) {
    return service.read(org, p.getName(), space, ref, null, false);
  }

  @GetMapping("/spaces/{space}/questions/refs/{ref}/versions/{version}")
  VersionView version(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @PathVariable String ref,
      @PathVariable String version) {
    return service.read(org, p.getName(), space, ref, version, false);
  }

  @GetMapping("/spaces/{space}/questions/refs/{ref}/versions")
  List<VersionInfo> versions(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @PathVariable String ref,
      @RequestParam(defaultValue = "0") int after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.versions(org, p.getName(), space, ref, false, after, limit);
  }

  @GetMapping("/spaces/{space}/questions/refs/{ref}/maintenance")
  MaintenanceView maintenance(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @PathVariable String ref,
      @RequestParam(required = false) String version) {
    return service.maintenance(org, p.getName(), space, ref, version);
  }

  @PostMapping("/question-drafts/{draft}/attachments")
  AttachmentMeta upload(
      Principal p,
      @PathVariable String org,
      @PathVariable String draft,
      @RequestParam long revision,
      @RequestParam Purpose purpose,
      @RequestPart("file") MultipartFile file)
      throws java.io.IOException {
    return service.upload(
        org,
        p.getName(),
        draft,
        revision,
        purpose,
        file.getOriginalFilename(),
        file.getContentType(),
        file.getBytes());
  }

  @GetMapping("/question-drafts/{draft}/attachments/{file}")
  ResponseEntity<byte[]> draftFile(
      Principal p,
      @PathVariable String org,
      @PathVariable String draft,
      @PathVariable String file) {
    return download(service.draftFile(org, p.getName(), draft, file));
  }

  @GetMapping("/spaces/{space}/questions/refs/{ref}/versions/{version}/attachments/{file}")
  ResponseEntity<byte[]> file(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @PathVariable String ref,
      @PathVariable String version,
      @PathVariable String file,
      @RequestParam(defaultValue = "false") boolean answer) {
    return download(
        service.versionFile(org, p.getName(), space, ref, version, file, answer, false));
  }

  static ResponseEntity<byte[]> download(Attachment a) {
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(a.mimeType()))
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment()
                .filename(a.fileName(), StandardCharsets.UTF_8)
                .build()
                .toString())
        .header("X-Content-Type-Options", "nosniff")
        .cacheControl(CacheControl.noStore())
        .body(a.fileData());
  }
}
