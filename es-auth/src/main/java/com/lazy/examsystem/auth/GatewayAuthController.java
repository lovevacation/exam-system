package com.lazy.examsystem.auth;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(name = "exam.auth.mode", havingValue = "gateway")
public class GatewayAuthController {
  private final AccountSessions sessions;
  private final GatewayIdentity gateway;

  public GatewayAuthController(AccountSessions sessions, GatewayIdentity gateway) {
    this.sessions = sessions;
    this.gateway = gateway;
  }

  @GetMapping("/internal/auth/verify")
  ResponseEntity<Void> verify(
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @RequestHeader("X-Exam-Audience") String audience,
      @RequestHeader("X-Forwarded-Method") String method,
      @RequestHeader("X-Forwarded-Uri") String uri) {
    return ResponseEntity.noContent()
        .header(
            GatewayIdentity.HEADER,
            gateway.sign(sessions.verify(authorization), audience, method, uri))
        .build();
  }
}
