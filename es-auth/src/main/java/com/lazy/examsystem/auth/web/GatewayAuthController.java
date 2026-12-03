package com.lazy.examsystem.auth.web;

import com.lazy.examsystem.auth.config.AuthProperties;
import com.lazy.examsystem.auth.service.AccountSessions;
import com.lazy.examsystem.auth.service.GatewayIdentity;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 认证网关转发的会话并签发本次上游请求的内部凭据。 */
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
                sessions.authenticate(browser.authorization(request, method)), audience, method, uri))
        .build();
  }
}
