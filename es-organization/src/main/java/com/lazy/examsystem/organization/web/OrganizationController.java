package com.lazy.examsystem.organization.web;

import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.organization.service.OrganizationCommands;
import com.lazy.examsystem.organization.service.OrganizationService;
import com.lazy.examsystem.organization.service.OrganizationTemplates;
import com.lazy.examsystem.persistence.Rows.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 提供机构人员、层级、角色、权限和审计接口。 */
@RestController
@RequestMapping("/api")
public class OrganizationController {
  private final OrganizationService service;

  private final OrganizationCommands commands;
  private final OrganizationTemplates templates;

  public OrganizationController(
      OrganizationService service, OrganizationCommands commands, OrganizationTemplates templates) {
    this.templates = templates;
    this.commands = commands;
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

  public record MemberByLogin(
      @NotBlank String contextNodeId,
      @NotBlank @Size(max = 200) String login,
      @NotBlank @Size(max = 200) String name) {}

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

  @GetMapping("/platform/accounts")
  ResponseEntity<OrganizationService.AccountSummary> lookupAccount(
      Principal p, @RequestParam String login) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(service.lookupAccount(p.getName(), login));
  }

  @PostMapping("/platform/organizations")
  Organization org(Principal p, @Valid @RequestBody OrgInput in) {
    return service.create(p.getName(), in.name(), in.accountId());
  }

  @GetMapping("/me/platform-access")
  ResponseEntity<OrganizationService.PlatformAccess> platformAccess(Principal p) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(service.platformAccess(p.getName()));
  }

  @GetMapping("/me/organizations")
  java.util.List<Organization> organizations(
      Principal p,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "50") int limit) {
    return service.organizations(p.getName(), after, limit);
  }

  @GetMapping("/me/previous-bindings")
  ResponseEntity<java.util.List<com.lazy.examsystem.persistence.OrgMapper.PreviousBinding>>
      previousBindings(
          Principal p,
          @RequestParam(defaultValue = "20") int limit,
          @RequestParam(defaultValue = "0") int offset) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(service.previousBindings(p.getName(), limit, offset));
  }

  @PostMapping("/me/previous-bindings/{org}/{member}")
  ResponseEntity<Void> reclaimOwnBinding(
      Principal p, @PathVariable String org, @PathVariable String member) {
    service.claimPreviousBinding(org, p.getName(), member);
    return ResponseEntity.noContent().build();
  }

  @GetMapping("/organizations/{org}/directory/{directory}")
  java.util.List<?> directory(
      Principal p,
      @PathVariable String org,
      @PathVariable OrganizationService.Directory directory,
      @RequestParam(defaultValue = "") String after,
      @RequestParam(defaultValue = "50") int limit) {
    return service.directory(org, p.getName(), directory, after, limit);
  }

  @GetMapping("/organizations/{org}")
  Map<String, Object> view(Principal p, @PathVariable String org) {
    return service.view(org, p.getName());
  }

  @GetMapping("/organizations/{org}/management-nodes")
  java.util.List<Node> managementNodes(Principal p, @PathVariable String org) {
    return service.managementNodes(org, p.getName());
  }

  public record ApplyTemplate(
      @NotBlank String contextNodeId,
      @NotBlank String templateId,
      @Size(max = 100) String branchName,
      boolean includeSpaces,
      @NotNull @Min(0) Long revision) {}

  @GetMapping("/organizations/{org}/configuration-templates")
  List<OrganizationTemplates.Choice> configurationTemplates(
      Principal p, @PathVariable String org, @RequestParam String contextNodeId) {
    return templates.catalog(org, p.getName(), contextNodeId);
  }

  @PostMapping("/organizations/{org}/configuration-templates")
  OrganizationTemplates.Applied applyTemplate(
      Principal p,
      @PathVariable String org,
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody ApplyTemplate in) {
    var context = new OrganizationService.ManagementContext(in.contextNodeId(), null);
    return commands.create(
        org,
        p.getName(),
        context,
        in.contextNodeId(),
        "configuration-template",
        key,
        in.revision(),
        in,
        OrganizationTemplates.Applied.class,
        () ->
            templates.apply(
                org,
                p.getName(),
                in.contextNodeId(),
                in.templateId(),
                in.branchName(),
                in.includeSpaces()));
  }

  @PostMapping("/organizations/{org}/members")
  Member member(
      Principal p,
      @PathVariable String org,
      @RequestHeader(value = "Idempotency-Key", required = false) String key,
      @RequestHeader(value = "X-Policy-Revision", required = false) Long revision,
      @Valid @RequestBody MemberInput in) {
    return commands.create(
        org,
        p.getName(),
        in.context(),
        null,
        "member",
        key,
        revision,
        in,
        Member.class,
        () -> service.addMember(org, p.getName(), in.context(), in.accountId(), in.name()));
  }

  @PostMapping("/organizations/{org}/members/by-login")
  Member memberByLogin(
      Principal p,
      @PathVariable String org,
      @RequestHeader(value = "Idempotency-Key", required = false) String key,
      @RequestHeader(value = "X-Policy-Revision", required = false) Long revision,
      @Valid @RequestBody MemberByLogin in) {
    var context = new OrganizationService.ManagementContext(in.contextNodeId(), null);
    return commands.create(
        org,
        p.getName(),
        context,
        null,
        "member-by-login",
        key,
        revision,
        in,
        Member.class,
        () -> service.addMemberByLogin(org, p.getName(), context, in.login(), in.name()));
  }

  @PostMapping("/organizations/{org}/nodes")
  Node node(
      Principal p,
      @PathVariable String org,
      @RequestHeader(value = "Idempotency-Key", required = false) String key,
      @RequestHeader(value = "X-Policy-Revision", required = false) Long revision,
      @Valid @RequestBody NodeInput in) {
    return commands.create(
        org,
        p.getName(),
        in.context(),
        in.parentId(),
        "node",
        key,
        revision,
        in,
        Node.class,
        () -> service.addNode(org, p.getName(), in.context(), in.parentId(), in.name()));
  }

  @PostMapping("/organizations/{org}/roles")
  Role role(
      Principal p,
      @PathVariable String org,
      @RequestHeader(value = "Idempotency-Key", required = false) String key,
      @RequestHeader(value = "X-Policy-Revision", required = false) Long revision,
      @Valid @RequestBody RoleInput in) {
    return commands.create(
        org,
        p.getName(),
        in.context(),
        in.nodeId(),
        "role",
        key,
        revision,
        in,
        Role.class,
        () ->
            service.addRole(
                org, p.getName(), in.context(), in.nodeId(), in.parentRoleId(), in.name()));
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

  @PutMapping("/organizations/{org}/nodes/{node}/members/{member}/categories/{category}")
  void category(
      Principal p,
      @PathVariable String org,
      @PathVariable String node,
      @PathVariable String member,
      @PathVariable com.lazy.examsystem.persistence.OrgMapper.Category category,
      @Valid @RequestBody AppointmentInput in) {
    service.affiliation(org, p.getName(), in.context(), node, member, category, in.assigned());
  }

  record MemberState(
      @NotBlank String contextNodeId,
      @NotNull OrganizationService.MemberAction action,
      @NotNull Long revision) {}

  @PutMapping("/organizations/{org}/members/{member}/state")
  void memberState(
      Principal p,
      @PathVariable String org,
      @PathVariable String member,
      @Valid @RequestBody MemberState in) {
    service.memberState(
        org,
        p.getName(),
        new OrganizationService.ManagementContext(in.contextNodeId(), null),
        member,
        in.action(),
        in.revision());
  }

  @PostMapping("/organizations/{org}/members/{member}/reclaim")
  void reclaim(Principal p, @PathVariable String org, @PathVariable String member) {
    service.claimPreviousBinding(org, p.getName(), member);
  }

  record RoleState(
      @NotBlank String contextNodeId,
      String parentRoleId,
      @NotNull Boolean enabled,
      @NotNull Boolean deleted,
      @NotNull Long revision) {}

  @PutMapping("/organizations/{org}/roles/{role}/state")
  void roleState(
      Principal p,
      @PathVariable String org,
      @PathVariable String role,
      @Valid @RequestBody RoleState in) {
    service.roleState(
        org,
        p.getName(),
        new OrganizationService.ManagementContext(in.contextNodeId(), null),
        role,
        in.parentRoleId(),
        in.enabled(),
        in.deleted(),
        in.revision());
  }

  record NodeState(
      @NotBlank String contextNodeId,
      String parentId,
      @NotNull Boolean deleted,
      @NotNull Long revision) {}

  @PutMapping("/organizations/{org}/nodes/{node}/state")
  void nodeState(
      Principal p,
      @PathVariable String org,
      @PathVariable String node,
      @Valid @RequestBody NodeState in) {
    service.nodeState(
        org,
        p.getName(),
        new OrganizationService.ManagementContext(in.contextNodeId(), null),
        node,
        in.parentId(),
        in.deleted(),
        in.revision());
  }

  @GetMapping("/organizations/{org}/roles/{role}/members")
  java.util.List<OrganizationService.IdentityMember> identityMembers(
      Principal p, @PathVariable String org, @PathVariable String role) {
    return service.identityMembers(org, p.getName(), role);
  }

  @PostMapping("/organizations/{org}/spaces")
  Map<String, String> space(
      Principal p,
      @PathVariable String org,
      @RequestHeader(value = "Idempotency-Key", required = false) String key,
      @RequestHeader(value = "X-Policy-Revision", required = false) Long revision,
      @Valid @RequestBody SpaceInput in) {
    return Map.of(
        "id",
        commands.create(
            org,
            p.getName(),
            in.context(),
            null,
            "space",
            key,
            revision,
            in,
            String.class,
            () -> service.createSpace(org, p.getName(), in.context(), in.name())));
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
      @RequestParam(defaultValue = "0") int offset,
      @RequestParam(required = false) String action,
      @RequestParam(required = false) String target,
      @RequestParam(required = false) String by,
      @RequestParam(required = false) LocalDateTime beforeAt,
      @RequestParam(required = false) String beforeId) {
    return service.audits(
        org,
        p.getName(),
        new OrganizationService.ManagementContext(contextNodeId, actorRole),
        limit,
        offset,
        action,
        target,
        by, beforeAt, beforeId);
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
