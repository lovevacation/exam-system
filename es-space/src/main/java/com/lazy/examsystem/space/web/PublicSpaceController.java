package com.lazy.examsystem.space.web;

import com.lazy.examsystem.persistence.SpaceRows.*;
import com.lazy.examsystem.space.service.SpaceService;
import com.lazy.examsystem.space.service.SpaceService.*;
import java.util.List;
import org.springframework.web.bind.annotation.*;

/** 提供公开空间与目录读取接口。 */
@RestController
@RequestMapping("/api/public/organizations/{org}/spaces")
public class PublicSpaceController {
  private final SpaceService service;

  public PublicSpaceController(SpaceService service) {
    this.service = service;
  }

  @GetMapping
  Page<SpaceView> list(
      @PathVariable String org,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "20") int limit) {
    return service.list(org, null, true, after, limit);
  }

  @GetMapping("/{space}")
  SpaceView read(@PathVariable String org, @PathVariable String space) {
    return service.read(org, null, space, true);
  }

  @GetMapping("/{space}/directories")
  List<Directory> directories(
      @PathVariable String org,
      @PathVariable String space,
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(defaultValue = "0") int offset) {
    return service.directories(org, null, space, true, limit, offset);
  }

  @GetMapping("/{space}/references")
  List<RefView> refs(
      @PathVariable String org,
      @PathVariable String space,
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(defaultValue = "0") int offset) {
    return service.refs(org, null, space, true, limit, offset);
  }
}
