package com.lazy.examsystem.organization.web;

import com.lazy.examsystem.common.Capability;
import com.lazy.examsystem.organization.service.OrganizationService;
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

  interface ScopedRequest {
    String contextNodeId();

    String actorRole();

    default OrganizationService.ManagementContext context() {
      return new OrganizationService.ManagementContext(contextNodeId(), actorRole());
    }
  }

  public record MemberInput(
      String contextNodeId,
      String actorRole,
      @NotBlank String accountId,
      @NotBlank @Size(max = 200) String name)
      implements ScopedRequest {}

  public record NodeInput(
      String contextNodeId,
      String actorRole,
      @NotBlank String parentId,
      @NotBlank @Size(max = 200) String name)
      implements ScopedRequest {}

  public record RoleInput(
      String contextNodeId,
      String actorRole,
      @NotBlank String nodeId,
      String parentRoleId,
      @NotBlank @Size(max = 200) String name)
      implements ScopedRequest {}

  public record GrantInput(String contextNodeId, String actorRole, Boolean allowed)
      implements ScopedRequest {}

  public record AppointmentInput(String contextNodeId, String actorRole, @NotNull Boolean assigned)
      implements ScopedRequest {}

  public record SpaceInput(
      String contextNodeId, String actorRole, @NotBlank @Size(max = 200) String name)
      implements ScopedRequest {}

  public record SpaceGrant(String contextNodeId, String actorRole, @Min(0) @Max(3) Integer level)
      implements ScopedRequest {}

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
    return service.addMember(org, p.getName(), in.context(), in.accountId(), in.name());
  }

  @PostMapping("/organizations/{org}/nodes")
  Node node(Principal p, @PathVariable String org, @Valid @RequestBody NodeInput in) {
    return service.addNode(org, p.getName(), in.context(), in.parentId(), in.name());
  }

  @PostMapping("/organizations/{org}/roles")
  Role role(Principal p, @PathVariable String org, @Valid @RequestBody RoleInput in) {
    return service.addRole(
        org, p.getName(), in.context(), in.nodeId(), in.parentRoleId(), in.name());
  }

  @PutMapping("/organizations/{org}/roles/{role}/capabilities/{code}")
  void grant(
      Principal p,
      @PathVariable String org,
      @PathVariable String role,
      @PathVariable Capability code,
      @Valid @RequestBody GrantInput in) {
    service.configure(org, p.getName(), in.context(), role, code, in.allowed());
  }

  @PutMapping("/organizations/{org}/roles/{role}/members/{member}")
  void assign(
      Principal p,
      @PathVariable String org,
      @PathVariable String role,
      @PathVariable String member,
      @Valid @RequestBody AppointmentInput in) {
    service.appointment(org, p.getName(), in.context(), role, member, in.assigned());
  }

  @PutMapping("/organizations/{org}/nodes/{node}/members/{member}")
  void nodeMembership(
      Principal p,
      @PathVariable String org,
      @PathVariable String node,
      @PathVariable String member,
      @Valid @RequestBody AppointmentInput in) {
    service.nodeMembership(org, p.getName(), in.context(), node, member, in.assigned());
  }

  @GetMapping("/organizations/{org}/roles/{role}/members")
  java.util.List<OrganizationService.IdentityMember> identityMembers(
      Principal p, @PathVariable String org, @PathVariable String role) {
    return service.identityMembers(org, p.getName(), role);
  }

  @PostMapping("/organizations/{org}/spaces")
  Map<String, String> space(
      Principal p, @PathVariable String org, @Valid @RequestBody SpaceInput in) {
    return Map.of("id", service.createSpace(org, p.getName(), in.context(), in.name()));
  }

  @PutMapping("/organizations/{org}/roles/{role}/spaces/{space}")
  void access(
      Principal p,
      @PathVariable String org,
      @PathVariable String role,
      @PathVariable String space,
      @Valid @RequestBody SpaceGrant in) {
    service.configureSpace(org, p.getName(), in.context(), role, space, in.level());
  }

  @GetMapping("/organizations/{org}/audit-events")
  java.util.List<Audit> audits(
      Principal p,
      @PathVariable String org,
      @RequestParam(required = false) String contextNodeId,
      @RequestParam(required = false) String actorRole,
      @RequestParam(defaultValue = "100") int limit,
      @RequestParam(defaultValue = "0") int offset) {
    return service.audits(
        org,
        p.getName(),
        new OrganizationService.ManagementContext(contextNodeId, actorRole),
        limit,
        offset);
  }

  @GetMapping("/organizations/{org}/permissions")
  Map<String, Object> permissions(
      Principal p,
      @PathVariable String org,
      @RequestParam String node,
      @RequestParam(required = false) String space) {
    return service.permissions(org, p.getName(), node, space);
  }

  public record LearningPolicy(
      @NotBlank String contextNodeId,
      @NotNull @Min(0) Long revision,
      @NotNull Integer sessionSeconds,
      @NotNull Integer scoreSeconds) {}

  @PutMapping("/organizations/{org}/learning-policy")
  void learningPolicy(
      Principal p, @PathVariable String org, @Valid @RequestBody LearningPolicy in) {
    service.learningPolicy(
        org,
        p.getName(),
        new OrganizationService.ManagementContext(in.contextNodeId(), null),
        in.revision(),
        in.sessionSeconds(),
        in.scoreSeconds());
  }
}
