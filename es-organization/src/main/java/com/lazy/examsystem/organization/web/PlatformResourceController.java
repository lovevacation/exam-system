package com.lazy.examsystem.organization.web;

import com.lazy.examsystem.organization.persistence.PlatformResourceMapper.Resource;
import com.lazy.examsystem.organization.service.PlatformResourceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.List;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** 提供平台资料的公开浏览和管理员发布入口。 */
@RestController
@RequestMapping("/api")
public class PlatformResourceController {
  private final PlatformResourceService resources;

  public PlatformResourceController(PlatformResourceService resources) {
    this.resources = resources;
  }

  public record Create(
      @NotBlank @Size(max = 200) String title, @NotBlank @Size(max = 4000) String description) {}

  public record Visibility(@NotNull Boolean published) {}

  @GetMapping("/public/platform/resources")
  ResponseEntity<List<Resource>> publicList(
      @RequestParam(defaultValue = "") String after, @RequestParam(defaultValue = "50") int limit) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(resources.publicList(after, limit));
  }

  @GetMapping("/public/platform/resources/{id}")
  ResponseEntity<Resource> publicDetail(@PathVariable String id) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(resources.publicDetail(id));
  }

  @GetMapping(
      value = "/public/platform/resources/{id}/attachment",
      produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
  ResponseEntity<byte[]> attachment(@PathVariable String id) {
    var file = resources.publicFile(id);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .contentType(MediaType.APPLICATION_OCTET_STREAM)
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment()
                .filename(file.fileName(), StandardCharsets.UTF_8)
                .build()
                .toString())
        .header("X-Content-Type-Options", "nosniff")
        .body(file.fileData());
  }

  @GetMapping("/platform/resources")
  List<Resource> manage(
      Principal principal,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "50") int limit) {
    return resources.manage(principal.getName(), after, limit);
  }

  @PostMapping(value = "/platform/resources", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  Resource create(
      Principal principal,
      @Valid @RequestPart("metadata") Create input,
      @RequestPart(value = "file", required = false) MultipartFile file)
      throws IOException {
    String name = file == null ? null : file.getOriginalFilename();
    if (name != null)
      name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
    return resources.create(
        principal.getName(),
        input.title(),
        input.description(),
        name,
        file == null ? null : file.getBytes());
  }

  @PutMapping("/platform/resources/{id}/visibility")
  ResponseEntity<Void> visibility(
      Principal principal, @PathVariable String id, @Valid @RequestBody Visibility input) {
    resources.visibility(principal.getName(), id, input.published());
    return ResponseEntity.noContent().build();
  }
}
