package com.lazy.examsystem.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@ConditionalOnExpression("'${exam.auth.mode}' == 'session' or '${exam.auth.mode}' == 'gateway'")
public class SessionController {
  private final AccountSessions sessions;
  private final boolean gateway;

  public SessionController(AccountSessions sessions, AuthProperties properties) {
    this.sessions = sessions;
    this.gateway = properties.mode().equals("gateway");
  }

  public record Login(
      @NotBlank @Size(max = 200) String login, @NotBlank @Size(max = 72) String password) {}

  public record Select(@NotBlank @Size(max = 36) String orgId) {}

  public record ChangePassword(
      @NotBlank @Size(max = 72) String currentPassword,
      @NotBlank @Size(min = 12, max = 72) String newPassword) {}

  public record SessionView(
      String accountId, java.time.Instant expiresAt, String orgId, String memberId) {
    static SessionView from(AccountSessions.Session session) {
      return new SessionView(
          session.accountId(), session.expiresAt(), session.orgId(), session.memberId());
    }
  }

  @PostMapping("/login")
  ResponseEntity<AccountSessions.Ticket> login(
      @Valid @RequestBody Login input, HttpServletRequest request) {
    String source = gateway ? request.getHeader("X-Exam-Client") : null;
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(
            sessions.login(
                input.login(),
                input.password(),
                source == null ? request.getRemoteAddr() : source));
  }

  @GetMapping("/session")
  ResponseEntity<SessionView> session(
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(SessionView.from(sessions.verify(authorization).session()));
  }

  @PutMapping("/organization")
  ResponseEntity<SessionView> select(
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @Valid @RequestBody Select input) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(SessionView.from(sessions.select(authorization, input.orgId())));
  }

  @PostMapping("/logout")
  ResponseEntity<Void> logout(
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    sessions.logout(authorization);
    return ResponseEntity.noContent().build();
  }

  @DeleteMapping("/organization")
  ResponseEntity<Void> clearOrganization(
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    sessions.clearOrganization(authorization);
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/logout-all")
  ResponseEntity<Void> logoutAll(
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    sessions.logoutAll(authorization);
    return ResponseEntity.noContent().build();
  }

  @PutMapping("/password")
  ResponseEntity<Void> changePassword(
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @Valid @RequestBody ChangePassword input) {
    sessions.changePassword(authorization, input.currentPassword(), input.newPassword());
    return ResponseEntity.noContent().build();
  }
}
