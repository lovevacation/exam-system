package com.lazy.examsystem.auth.web;

import com.lazy.examsystem.auth.config.AuthProperties;
import com.lazy.examsystem.auth.service.AccountSessions;
import com.lazy.examsystem.auth.service.SessionAccounts;
import com.lazy.examsystem.auth.service.SessionAccounts.BrowserSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

/** 处理登录、Cookie 生命周期和当前机构选择。 */
@RestController
@RequestMapping("/api/auth")
@ConditionalOnExpression("'${exam.auth.mode}' == 'session' or '${exam.auth.mode}' == 'gateway'")
public class SessionController {
  private final AccountSessions sessions;
  private final SessionAccounts accounts;
  private final BrowserSessionCookie browser;
  private final boolean gateway;

  public SessionController(AccountSessions sessions, SessionAccounts accounts, AuthProperties properties) {
    this.sessions = sessions;
    this.accounts = accounts;
    this.browser = new BrowserSessionCookie(properties);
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
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(sessions.login(input.login(), input.password(), source(request)));
  }

  @PostMapping("/browser-login")
  ResponseEntity<Void> browserLogin(@Valid @RequestBody Login input, HttpServletRequest request) {
    browser.requireSameOriginWrite(request);
    var ticket = sessions.login(input.login(), input.password(), source(request));
    return ResponseEntity.noContent()
        .cacheControl(CacheControl.noStore())
        .header(HttpHeaders.SET_COOKIE, browser.issue(ticket).toString())
        .build();
  }

  @GetMapping("/browser-session")
  ResponseEntity<BrowserSession> browserSession(HttpServletRequest request) {
    var session = sessions.authenticate(browser.browserAuthorization(request, request.getMethod()));
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(accounts.browserSession(session));
  }

  @GetMapping("/session")
  ResponseEntity<SessionView> session(HttpServletRequest request) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(SessionView.from(sessions.authenticate(authorization(request))));
  }

  @PutMapping("/organization")
  ResponseEntity<SessionView> select(HttpServletRequest request, @Valid @RequestBody Select input) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(SessionView.from(sessions.select(authorization(request), input.orgId())));
  }

  @PostMapping("/logout")
  ResponseEntity<Void> logout(HttpServletRequest request) {
    sessions.logout(authorization(request));
    return closedSession(request);
  }

  @DeleteMapping("/organization")
  ResponseEntity<Void> clearOrganization(HttpServletRequest request) {
    sessions.clearOrganization(authorization(request));
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/logout-all")
  ResponseEntity<Void> logoutAll(HttpServletRequest request) {
    sessions.logoutAll(authorization(request));
    return closedSession(request);
  }

  @PutMapping("/password")
  ResponseEntity<Void> changePassword(
      HttpServletRequest request, @Valid @RequestBody ChangePassword input) {
    sessions.changePassword(authorization(request), input.currentPassword(), input.newPassword());
    return closedSession(request);
  }

  private String source(HttpServletRequest request) {
    String forwarded = gateway ? request.getHeader("X-Exam-Client") : null;
    return forwarded == null ? request.getRemoteAddr() : forwarded;
  }

  private String authorization(HttpServletRequest request) {
    return browser.authorization(request, request.getMethod());
  }

  private ResponseEntity<Void> closedSession(HttpServletRequest request) {
    var response = ResponseEntity.noContent().cacheControl(CacheControl.noStore());
    if (!browser.usesBearer(request))
      response.header(HttpHeaders.SET_COOKIE, browser.expire().toString());
    return response.build();
  }
}
