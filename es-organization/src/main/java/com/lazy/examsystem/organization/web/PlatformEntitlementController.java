package com.lazy.examsystem.organization.web;

import com.lazy.examsystem.identity.service.PlatformEntitlements;
import com.lazy.examsystem.identity.service.PlatformEntitlements.*;
import com.lazy.examsystem.organization.service.PlatformEntitlementService;
import com.lazy.examsystem.organization.service.PlatformEntitlementService.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.time.LocalDateTime;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 提供平台 VIP 管理与当前账号的权益查询。 */
@RestController
@RequestMapping("/api")
public class PlatformEntitlementController {
  private final PlatformEntitlementService service;
  private final PlatformEntitlements entitlements;

  public PlatformEntitlementController(PlatformEntitlementService service, PlatformEntitlements entitlements) {
    this.service = service;
    this.entitlements = entitlements;
  }

  public record VipInput(@NotNull @Min(0) Long revision, @NotNull LocalDateTime startsAt,
                         @NotNull LocalDateTime expiresAt) {}

  @GetMapping("/me/platform-entitlements")
  ResponseEntity<Access> myEntitlements(Principal principal) {
    return current(entitlements.access(principal.getName()));
  }

  @GetMapping("/organizations/{org}/ai-access")
  ResponseEntity<OrganizationAi> organizationAi(Principal principal, @PathVariable String org) {
    return current(entitlements.organizationAi(org, principal.getName()));
  }

  @GetMapping("/public/organizations")
  PublicOrganizations publicOrganizations(
      @RequestParam(defaultValue = "") String after, @RequestParam(defaultValue = "20") int limit) {
    return service.directory(after, limit);
  }

  @GetMapping("/platform/accounts/{account}/vip")
  ResponseEntity<VipView> vip(Principal principal, @PathVariable String account) {
    return current(service.vip(principal.getName(), account));
  }

  @PutMapping("/platform/accounts/{account}/vip")
  ResponseEntity<VipView> grantVip(
      Principal principal, @PathVariable String account, @Valid @RequestBody VipInput in) {
    return current(service.grant(principal.getName(), account, in.revision(), in.startsAt(), in.expiresAt()));
  }

  @DeleteMapping("/platform/accounts/{account}/vip")
  ResponseEntity<VipView> revokeVip(
      Principal principal, @PathVariable String account, @RequestParam @Min(1) long revision) {
    return current(service.revoke(principal.getName(), account, revision));
  }

  private <T> ResponseEntity<T> current(T body) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
  }
}
