package com.lazy.examsystem.paper.web;

import com.lazy.examsystem.paper.model.PaperModel.*;
import com.lazy.examsystem.paper.model.PaperSnapshotModel;
import com.lazy.examsystem.paper.persistence.PaperRows.Summary;
import com.lazy.examsystem.paper.service.PaperService;
import com.lazy.examsystem.paper.service.PaperService.*;
import com.lazy.examsystem.question.model.QuestionContent;
import com.lazy.examsystem.question.web.AttachmentResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 提供组卷编辑、抽题预览以及快照入口。 */
@RestController
@RequestMapping("/api/organizations/{org}/papers")
public class PaperController {
  private final PaperService service;

  public PaperController(PaperService service) {
    this.service = service;
  }

  public record Create(@NotBlank @Size(max = 200) String title) {}

  public record Revision(@NotNull @Min(0) Long revision) {}

  public record Layout(
      @NotNull @Min(0) Long revision,
      @NotBlank @Size(max = 200) String title,
      @NotNull Structure structure,
      boolean clearAffected) {}

  public record Manual(
      @NotNull @Min(0) Long revision,
      @NotBlank String spaceId,
      @NotBlank String refId,
      @NotBlank String versionId,
      Boolean locked) {}

  public record Lock(@NotNull @Min(0) Long revision, @NotNull Boolean locked) {}

  public record Fill(
      @NotNull @Min(0) Long revision,
      @NotNull FillMode mode,
      Long seed,
      @Size(max = 64) String expectedPoolDigest,
      @Size(max = 40) String selectionStrategy) {
    public Fill {
      if (mode == null) mode = FillMode.EMPTY;
    }
  }

  public record Transfer(@NotNull @Min(0) Long revision, @NotBlank String memberId) {}

  @PostMapping
  View create(
      Principal p,
      @PathVariable String org,
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody Create in) {
    return service.create(org, p.getName(), in.title(), key);
  }

  @GetMapping
  Page<Summary> list(
      Principal p,
      @PathVariable String org,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.list(org, p.getName(), after, limit);
  }

  @GetMapping("/{paper}")
  View read(Principal p, @PathVariable String org, @PathVariable String paper) {
    return service.read(org, p.getName(), paper);
  }

  @PutMapping("/{paper}/structure")
  View layout(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @Valid @RequestBody Layout in) {
    return service.update(
        org, p.getName(), paper, in.revision(), in.title(), in.structure(), in.clearAffected());
  }

  @PutMapping("/{paper}/items/{position}")
  View manual(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @PathVariable String position,
      @Valid @RequestBody Manual in) {
    return service.manual(
        org,
        p.getName(),
        paper,
        in.revision(),
        position,
        in.spaceId(),
        in.refId(),
        in.versionId(),
        in.locked() == null || in.locked());
  }

  @PutMapping("/{paper}/items/{position}/lock")
  View lock(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @PathVariable String position,
      @Valid @RequestBody Lock in) {
    return service.itemLock(org, p.getName(), paper, in.revision(), position, in.locked());
  }

  @DeleteMapping("/{paper}/items/{position}")
  View clear(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @PathVariable String position,
      @RequestParam long revision) {
    return service.clear(org, p.getName(), paper, revision, position);
  }

  @PostMapping("/{paper}/fill-preview")
  Preview preview(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @Valid @RequestBody Fill in) {
    return service.preview(org, p.getName(), paper, in.revision(), in.mode(), in.seed(), in.selectionStrategy());
  }

  @PostMapping("/{paper}/fill")
  View fill(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @Valid @RequestBody Fill in) {
    return service.fill(
        org, p.getName(), paper, in.revision(), in.mode(), in.seed(), in.expectedPoolDigest(), in.selectionStrategy());
  }

  public record SnapshotSubmit(
      @NotNull @Min(0) Long revision, @NotNull PaperSnapshotModel.Submission snapshot) {}

  @GetMapping("/{paper}/snapshot-draft")
  PaperSnapshotModel.EditorDraft snapshotDraft(
      Principal p, @PathVariable String org, @PathVariable String paper) {
    return service.snapshotDraft(org, p.getName(), paper);
  }

  @PostMapping("/{paper}/snapshots")
  PaperSnapshotModel.View snapshotSubmit(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @Valid @RequestBody SnapshotSubmit in) {
    return service.submitSnapshot(org, p.getName(), paper, in.revision(), in.snapshot());
  }

  @GetMapping("/{paper}/snapshots")
  java.util.List<PaperSnapshotModel.Info> snapshots(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @RequestParam(defaultValue = "0") int after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.snapshotList(org, p.getName(), paper, after, limit);
  }

  @GetMapping("/{paper}/snapshots/{snapshot}")
  PaperSnapshotModel.View snapshot(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @PathVariable String snapshot) {
    return service.snapshot(org, p.getName(), paper, snapshot);
  }

  @GetMapping("/{paper}/snapshots/{snapshot}/items/{position}/reference-answer")
  QuestionContent snapshotAnswer(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @PathVariable String snapshot,
      @PathVariable String position) {
    return service.snapshotAnswer(org, p.getName(), paper, snapshot, position);
  }

  @GetMapping("/{paper}/snapshots/{snapshot}/items/{position}/attachments/{file}")
  ResponseEntity<byte[]> snapshotFile(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @PathVariable String snapshot,
      @PathVariable String position,
      @PathVariable String file,
      @RequestParam(defaultValue = "false") boolean answer) {
    return AttachmentResponse.download(
        service.snapshotFile(org, p.getName(), paper, snapshot, position, file, answer));
  }

  @GetMapping("/{paper}/items/{position}/source")
  com.lazy.examsystem.question.service.QuestionService.VersionView source(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @PathVariable String position) {
    return service.source(org, p.getName(), paper, null, position);
  }

  @GetMapping("/{paper}/snapshots/{snapshot}/items/{position}/source")
  com.lazy.examsystem.question.service.QuestionService.VersionView snapshotSource(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @PathVariable String snapshot,
      @PathVariable String position) {
    return service.source(org, p.getName(), paper, snapshot, position);
  }

  @PostMapping("/{paper}/complete")
  View complete(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @Valid @RequestBody Revision in) {
    return service.complete(org, p.getName(), paper, in.revision());
  }

  @PostMapping("/{paper}/reopen")
  View reopen(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @Valid @RequestBody Revision in) {
    return service.reopen(org, p.getName(), paper, in.revision());
  }

  @PostMapping("/{paper}/transfer")
  void transfer(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @Valid @RequestBody Transfer in) {
    service.transfer(org, p.getName(), paper, in.revision(), in.memberId());
  }

  @GetMapping("/{paper}/transfer-candidates")
  Page<TransferCandidate> transferCandidates(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.transferCandidates(org, p.getName(), paper, after, limit);
  }

  @DeleteMapping("/{paper}")
  void discard(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @RequestParam long revision) {
    service.discard(org, p.getName(), paper, revision);
  }

  @GetMapping("/{paper}/items/{position}/reference-answer")
  QuestionContent answer(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @PathVariable String position) {
    return service.referenceAnswer(org, p.getName(), paper, position);
  }

  @GetMapping("/{paper}/items/{position}/attachments/{file}")
  ResponseEntity<byte[]> file(
      Principal p,
      @PathVariable String org,
      @PathVariable String paper,
      @PathVariable String position,
      @PathVariable String file,
      @RequestParam(defaultValue = "false") boolean answer) {
    return AttachmentResponse.download(
        service.file(org, p.getName(), paper, position, file, answer));
  }
}
