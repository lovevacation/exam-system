package com.lazy.examsystem.exam.web;

import com.lazy.examsystem.common.permission.PeopleSelector.*;
import com.lazy.examsystem.exam.model.ExamModel;
import com.lazy.examsystem.exam.model.ExamModel.Page;
import com.lazy.examsystem.exam.model.GradingModel.*;
import com.lazy.examsystem.exam.model.GradingModel.Record;
import com.lazy.examsystem.exam.persistence.SubmissionJobMapper.FailedJob;
import com.lazy.examsystem.exam.service.GradingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.List;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

/** 提供阅卷分派、成绩更正和归档接口。 */
@RestController
@RequestMapping("/api/organizations/{org}")
public class GradingController {
  private final GradingService service;

  public GradingController(GradingService service) {
    this.service = service;
  }

  public record ArchiveRequest(@NotNull @Min(0) Long revision, @NotBlank String spaceId) {}

  @PostMapping("/exams/{exam}/archive")
  com.lazy.examsystem.exam.persistence.ExamMapper.Archive archive(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @Valid @RequestBody ArchiveRequest in) {
    return service.archive(org, p.getName(), exam, in.revision(), in.spaceId());
  }

  @GetMapping("/spaces/{space}/exam-archives")
  Page<ArchivedRoster> rosters(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.archivedRosters(org, p.getName(), space, after, limit);
  }

  @DeleteMapping("/spaces/{space}/exam-archives/{archive}/roster")
  void removeRoster(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @PathVariable String archive) {
    service.removeRosterReference(org, p.getName(), space, archive);
  }

  @GetMapping("/spaces/{space}/exam-archives/{archive}/roster")
  Page<ExamModel.Candidate> roster(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @PathVariable String archive,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.archivedRoster(org, p.getName(), space, archive, after, limit);
  }

  @GetMapping("/spaces/{space}/refs/{ref}/exam-content")
  Object archivedBody(
      Principal p, @PathVariable String org, @PathVariable String space, @PathVariable String ref) {
    return service.archivedBody(org, p.getName(), space, ref);
  }

  @GetMapping("/spaces/{space}/refs/{ref}/exam-content/items/{position}/attachments/{file}")
  ResponseEntity<byte[]> archivedFile(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @PathVariable String ref,
      @PathVariable String position,
      @PathVariable String file) {
    return attachment(service.archivedFile(org, p.getName(), space, ref, position, file));
  }

  public record Candidates(@NotNull List<Coordinate> selectors, String resultId) {}

  public record Assignments(@NotNull List<Assign> assignments) {}

  public record Open(@NotNull @Min(0) Long revision, @NotBlank String mode) {}

  public record RecoverSubmission(@NotNull @Min(0) Long recoveryRevision) {}

  @GetMapping("/exams/{exam}/submission-jobs/failed")
  Page<FailedJob> failedSubmissionJobs(
      Principal p, @PathVariable String org, @PathVariable String exam,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.failedSubmissionJobs(org, p.getName(), exam, after, limit);
  }

  @PostMapping("/exams/{exam}/submission-jobs/{attempt}/recover")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void recoverSubmissionJob(
      Principal p, @PathVariable String org, @PathVariable String exam, @PathVariable String attempt,
      @Valid @RequestBody RecoverSubmission request) {
    service.recoverSubmissionJob(org, p.getName(), exam, attempt, request.recoveryRevision());
  }

  @GetMapping("/exams/{exam}/results")
  Page<View> results(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.results(org, p.getName(), exam, after, limit);
  }

  @GetMapping("/exams/{exam}/archived-results")
  Page<View> archivedResults(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.archivedResults(org, p.getName(), exam, after, limit);
  }

  @GetMapping("/exams/{exam}/archived-results/{result}/changes")
  Page<Change> archivedChanges(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @PathVariable String result,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.archivedChanges(org, p.getName(), exam, result, after, limit);
  }

  @GetMapping("/exams/{exam}/results/{result}")
  View result(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @PathVariable String result) {
    return service.result(org, p.getName(), exam, result);
  }

  @GetMapping("/exams/{exam}/results/{result}/changes")
  Page<Change> changes(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @PathVariable String result,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.changes(org, p.getName(), exam, result, after, limit);
  }

  @PostMapping("/exams/{exam}/grading-candidates")
  List<Person> candidates(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @Valid @RequestBody Candidates in) {
    return service.candidates(org, p.getName(), exam, in.selectors(), in.resultId());
  }

  @PostMapping("/exams/{exam}/grading-assignments")
  List<TaskView> assign(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @Valid @RequestBody Assignments in) {
    return service.assign(org, p.getName(), exam, in.assignments());
  }

  @GetMapping("/exams/{exam}/grading-assignments")
  Page<TaskView> examTasks(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.examTasks(org, p.getName(), exam, after, limit);
  }

  @GetMapping("/exams/{exam}/results/{result}/work")
  Work ownerWork(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @PathVariable String result) {
    return service.ownerWork(org, p.getName(), exam, result);
  }

  @GetMapping("/exams/{exam}/my-result/items/{position}/attachments/{file}")
  ResponseEntity<byte[]> personalFile(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @PathVariable String position,
      @PathVariable String file) {
    return attachment(service.personalFile(org, p.getName(), exam, position, file));
  }

  private ResponseEntity<byte[]> attachment(
      com.lazy.examsystem.question.persistence.QuestionRows.Attachment a) {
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

  @GetMapping("/grading/tasks")
  Page<TaskView> tasks(
      Principal p,
      @PathVariable String org,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.tasks(org, p.getName(), after, limit);
  }

  @GetMapping("/grading/tasks/{task}")
  Work work(Principal p, @PathVariable String org, @PathVariable String task) {
    return service.work(org, p.getName(), task);
  }

  @PutMapping("/grading/tasks/{task}/scores")
  View save(
      Principal p, @PathVariable String org, @PathVariable String task, @RequestBody Update in) {
    return service.save(org, p.getName(), task, in);
  }

  @PostMapping("/grading/tasks/{task}/complete")
  Record complete(
      Principal p, @PathVariable String org, @PathVariable String task, @RequestBody Update in) {
    return service.complete(org, p.getName(), task, in);
  }

  @GetMapping("/grading/tasks/{task}/items/{position}/attachments/{file}")
  ResponseEntity<byte[]> file(
      Principal p,
      @PathVariable String org,
      @PathVariable String task,
      @PathVariable String position,
      @PathVariable String file,
      @RequestParam(defaultValue = "false") boolean answer) {
    var a = service.file(org, p.getName(), task, position, file, answer);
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

  @GetMapping("/grading/records")
  Page<Record> records(
      Principal p,
      @PathVariable String org,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.records(org, p.getName(), after, limit);
  }

  @GetMapping("/grading/records/{record}/result")
  View recordResult(Principal p, @PathVariable String org, @PathVariable String record) {
    return service.recordResult(org, p.getName(), record);
  }

  @GetMapping("/exams/{exam}/result-policy")
  Policy policy(Principal p, @PathVariable String org, @PathVariable String exam) {
    return service.policy(org, p.getName(), exam);
  }

  @PutMapping("/exams/{exam}/result-policy")
  Policy policy(
      Principal p,
      @PathVariable String org,
      @PathVariable String exam,
      @Valid @RequestBody Open in) {
    return service.policy(org, p.getName(), exam, in.revision(), in.mode());
  }

  @GetMapping("/exams/{exam}/my-result")
  Personal personal(Principal p, @PathVariable String org, @PathVariable String exam) {
    return service.personal(org, p.getName(), exam);
  }
}
