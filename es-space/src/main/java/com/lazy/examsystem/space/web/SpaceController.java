package com.lazy.examsystem.space.web;

import com.lazy.examsystem.persistence.Rows;
import com.lazy.examsystem.persistence.SpaceRows.*;
import com.lazy.examsystem.space.service.SpaceService;
import com.lazy.examsystem.space.service.SpaceService.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.List;
import org.springframework.web.bind.annotation.*;

/** 提供机构空间、目录与资源引用管理接口。 */
@RestController
@RequestMapping("/api/organizations/{org}/spaces")
public class SpaceController {
  private final SpaceService service;

  public SpaceController(SpaceService service) {
    this.service = service;
  }

  public record Update(
      @NotNull @Min(0) Long revision,
      @NotBlank @Size(max = 200) String name,
      @NotNull @Size(max = 2000) String description,
      @NotNull Status status,
      @NotNull Boolean publicRead) {}

  public record CreateDirectory(String parentId, @NotBlank @Size(max = 200) String name) {}

  public record RenameDirectory(
      @NotNull @Min(0) Long revision, @NotBlank @Size(max = 200) String name) {}

  public record Attach(@NotBlank String sourceRefId, String directoryId) {}

  @GetMapping
  Page<SpaceView> list(
      Principal p,
      @PathVariable String org,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.list(org, p.getName(), false, after, limit);
  }

  @GetMapping("/{space}")
  SpaceView read(Principal p, @PathVariable String org, @PathVariable String space) {
    return service.read(org, p.getName(), space, false);
  }

  @PutMapping("/{space}")
  Space update(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @Valid @RequestBody Update in) {
    return service.update(
        org,
        p.getName(),
        space,
        in.revision(),
        in.name(),
        in.description(),
        in.status(),
        in.publicRead());
  }

  @DeleteMapping("/{space}")
  void delete(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @RequestParam long revision) {
    service.delete(org, p.getName(), space, revision);
  }

  @GetMapping("/{space}/directories")
  List<Directory> directories(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(defaultValue = "0") int offset) {
    return service.directories(org, p.getName(), space, false, limit, offset);
  }

  @PostMapping("/{space}/directories")
  Directory createDirectory(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @Valid @RequestBody CreateDirectory in) {
    return service.createDirectory(org, p.getName(), space, in.parentId(), in.name());
  }

  @PutMapping("/{space}/directories/{directory}")
  Directory rename(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @PathVariable String directory,
      @Valid @RequestBody RenameDirectory in) {
    return service.renameDirectory(org, p.getName(), space, directory, in.revision(), in.name());
  }

  @DeleteMapping("/{space}/directories/{directory}")
  void deleteDirectory(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @PathVariable String directory,
      @RequestParam long revision) {
    service.deleteDirectory(org, p.getName(), space, directory, revision);
  }

  @GetMapping("/{space}/grants")
  List<Rows.Access> grants(Principal p, @PathVariable String org, @PathVariable String space) {
    return service.grants(org, p.getName(), space);
  }

  @GetMapping("/{space}/references")
  List<RefView> references(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @RequestParam(required = false) String directoryId,
      @RequestParam(required = false) SpaceService.ReferenceType type,
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(defaultValue = "0") int offset) {
    return service.refs(org, p.getName(), space, false, directoryId, type, limit, offset);
  }

  @PostMapping("/{space}/references")
  Ref attach(
      Principal p,
      @PathVariable String org,
      @PathVariable String space,
      @Valid @RequestBody Attach in) {
    return service.attach(org, p.getName(), space, in.sourceRefId(), in.directoryId());
  }

  @DeleteMapping("/{space}/references/{ref}")
  void remove(
      Principal p, @PathVariable String org, @PathVariable String space, @PathVariable String ref) {
    service.removeRef(org, p.getName(), space, ref);
  }
}
