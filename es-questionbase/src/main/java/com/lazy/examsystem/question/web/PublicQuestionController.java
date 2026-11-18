package com.lazy.examsystem.question.web;

import com.lazy.examsystem.question.*;
import com.lazy.examsystem.question.QuestionContent.*;
import com.lazy.examsystem.question.service.QuestionService;
import com.lazy.examsystem.question.service.QuestionService.*;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/public/organizations/{org}/spaces/{space}/questions")
public class PublicQuestionController {
  private final QuestionService service;

  public PublicQuestionController(QuestionService service) {
    this.service = service;
  }

  @GetMapping
  Page<BankItem> bank(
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
        null,
        space,
        true,
        new Filter(directoryId, type, state, difficulty, tag, q, after, limit));
  }

  @GetMapping("/refs/{ref}")
  VersionView read(@PathVariable String org, @PathVariable String space, @PathVariable String ref) {
    return service.read(org, null, space, ref, null, true);
  }

  @GetMapping("/refs/{ref}/versions/{version}")
  VersionView version(
      @PathVariable String org,
      @PathVariable String space,
      @PathVariable String ref,
      @PathVariable String version) {
    return service.read(org, null, space, ref, version, true);
  }

  @GetMapping("/refs/{ref}/versions")
  List<VersionInfo> versions(
      @PathVariable String org,
      @PathVariable String space,
      @PathVariable String ref,
      @RequestParam(defaultValue = "0") int after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.versions(org, null, space, ref, true, after, limit);
  }

  @GetMapping("/refs/{ref}/versions/{version}/attachments/{file}")
  ResponseEntity<byte[]> file(
      @PathVariable String org,
      @PathVariable String space,
      @PathVariable String ref,
      @PathVariable String version,
      @PathVariable String file) {
    return AttachmentResponse.download(
        service.versionFile(org, null, space, ref, version, file, false, true));
  }
}
