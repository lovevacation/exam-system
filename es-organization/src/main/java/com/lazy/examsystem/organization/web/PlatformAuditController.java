package com.lazy.examsystem.organization.web;

import com.lazy.examsystem.organization.model.PlatformAuditEvent;
import com.lazy.examsystem.organization.service.OrganizationService;
import java.security.Principal;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 平台管理员在此查询操作记录，响应仅包含定位操作所需的字段。 */
@RestController
public class PlatformAuditController {
  private final OrganizationService organizations;

  public PlatformAuditController(OrganizationService organizations) {
    this.organizations = organizations;
  }

  @GetMapping("/api/platform/audit-events")
  ResponseEntity<List<PlatformAuditEvent>> events(Principal principal,
      @RequestParam(defaultValue = "20") int limit, @RequestParam(defaultValue = "0") int offset,
      @RequestParam(required = false) LocalDateTime beforeAt,
      @RequestParam(required = false) String beforeId) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore())
        .body(organizations.platformAudit(principal.getName(), limit, offset, beforeAt, beforeId));
  }
}
