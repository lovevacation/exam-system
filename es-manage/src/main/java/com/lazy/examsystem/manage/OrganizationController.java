package com.lazy.examsystem.manage;

import com.lazy.examsystem.common.Capability;
import com.lazy.examsystem.persistence.Rows.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class OrganizationController {
  private final OrganizationService service;

  public OrganizationController(OrganizationService service) {
    this.service = service;
  }

  public record AccountInput(
      @NotBlank @Size(max = 200) String login,
      @NotBlank @Size(min = 12, max = 72) String password) {}

  public record OrgInput(@NotBlank @Size(max = 200) String name, @NotBlank String accountId) {}

  public record MemberInput(
      @NotBlank String actorRole,
      @NotBlank String accountId,
      @NotBlank @Size(max = 200) String name) {}

  public record NodeInput(
      @NotBlank String actorRole,
      @NotBlank String parentId,
      @NotBlank @Size(max = 200) String name) {}

  public record RoleInput(
      @NotBlank String actorRole,
      @NotBlank String nodeId,
      String parentRoleId,
      @NotBlank @Size(max = 200) String name) {}

  public record GrantInput(@NotBlank String actorRole, Boolean allowed) {}

  public record AppointmentInput(@NotBlank String actorRole, @NotNull Boolean assigned) {}

  public record SpaceInput(@NotBlank String actorRole, @NotBlank @Size(max = 200) String name) {}

  public record SpaceGrant(@NotBlank String actorRole, @Min(0) @Max(3) Integer level) {}

  @PostMapping("/platform/accounts")
  Map<String, String> account(Principal p, @Valid @RequestBody AccountInput in) {
    return Map.of("id", service.createAccount(p.getName(), in.login(), in.password()));
  }

  @PostMapping("/platform/organizations")
  Organization org(Principal p, @Valid @RequestBody OrgInput in) {
    return service.create(p.getName(), in.name(), in.accountId());
  }

  @GetMapping("/organizations/{org}")
  Map<String, Object> view(Principal p, @PathVariable String org) {
    return service.view(org, p.getName());
  }

  @PostMapping("/organizations/{org}/members")
  Member member(Principal p, @PathVariable String org, @Valid @RequestBody MemberInput in) {
    return service.addMember(org, p.getName(), in.actorRole(), in.accountId(), in.name());
  }

  @PostMapping("/organizations/{org}/nodes")
  Node node(Principal p, @PathVariable String org, @Valid @RequestBody NodeInput in) {
    return service.addNode(org, p.getName(), in.actorRole(), in.parentId(), in.name());
  }

  @PostMapping("/organizations/{org}/roles")
  Role role(Principal p, @PathVariable String org, @Valid @RequestBody RoleInput in) {
    return service.addRole(
        org, p.getName(), in.actorRole(), in.nodeId(), in.parentRoleId(), in.name());
  }

  @PutMapping("/organizations/{org}/roles/{role}/capabilities/{code}")
  void grant(
      Principal p,
      @PathVariable String org,
      @PathVariable String role,
      @PathVariable Capability code,
      @Valid @RequestBody GrantInput in) {
    service.configure(org, p.getName(), in.actorRole(), role, code, in.allowed());
  }

  @PutMapping("/organizations/{org}/roles/{role}/members/{member}")
  void assign(
      Principal p,
      @PathVariable String org,
      @PathVariable String role,
      @PathVariable String member,
      @Valid @RequestBody AppointmentInput in) {
    service.appointment(org, p.getName(), in.actorRole(), role, member, in.assigned());
  }

  @PutMapping("/organizations/{org}/nodes/{node}/members/{member}")
  void nodeMembership(
      Principal p,
      @PathVariable String org,
      @PathVariable String node,
      @PathVariable String member,
      @Valid @RequestBody AppointmentInput in) {
    service.nodeMembership(org, p.getName(), in.actorRole(), node, member, in.assigned());
  }

  @GetMapping("/organizations/{org}/roles/{role}/members")
  java.util.List<OrganizationService.IdentityMember> identityMembers(
      Principal p, @PathVariable String org, @PathVariable String role) {
    return service.identityMembers(org, p.getName(), role);
  }

  @PostMapping("/organizations/{org}/spaces")
  Map<String, String> space(
      Principal p, @PathVariable String org, @Valid @RequestBody SpaceInput in) {
    return Map.of("id", service.createSpace(org, p.getName(), in.actorRole(), in.name()));
  }

  @PutMapping("/organizations/{org}/roles/{role}/spaces/{space}")
  void access(
      Principal p,
      @PathVariable String org,
      @PathVariable String role,
      @PathVariable String space,
      @Valid @RequestBody SpaceGrant in) {
    service.configureSpace(org, p.getName(), in.actorRole(), role, space, in.level());
  }

  @GetMapping("/organizations/{org}/audit-events")
  java.util.List<Audit> audits(
      Principal p,
      @PathVariable String org,
      @RequestParam String actorRole,
      @RequestParam(defaultValue = "100") int limit,
      @RequestParam(defaultValue = "0") int offset) {
    return service.audits(org, p.getName(), actorRole, limit, offset);
  }

  @GetMapping("/organizations/{org}/permissions")
  Map<String, Object> permissions(
      Principal p,
      @PathVariable String org,
      @RequestParam String node,
      @RequestParam(required = false) String space) {
    return service.permissions(org, p.getName(), node, space);
  }
}
