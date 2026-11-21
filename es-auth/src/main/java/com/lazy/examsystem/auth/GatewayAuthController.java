package com.lazy.examsystem.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(name = "exam.auth.mode", havingValue = "gateway")
public class GatewayAuthController {
  private final AccountSessions sessions;
  private final GatewayIdentity gateway;
  private final BrowserSessionCookie browser;

  public GatewayAuthController(
      AccountSessions sessions, GatewayIdentity gateway, AuthProperties properties) {
    this.sessions = sessions;
    this.gateway = gateway;
    this.browser = new BrowserSessionCookie(properties);
  }

  @GetMapping("/internal/auth/verify")
  ResponseEntity<Void> verify(
      HttpServletRequest request,
      @RequestHeader("X-Exam-Audience") String audience,
      @RequestHeader("X-Forwarded-Method") String method,
      @RequestHeader("X-Forwarded-Uri") String uri) {
    return ResponseEntity.noContent()
        .header(
            GatewayIdentity.HEADER,
            gateway.sign(
                sessions.verify(browser.authorization(request, method)), audience, method, uri))
        .build();
  }
}
