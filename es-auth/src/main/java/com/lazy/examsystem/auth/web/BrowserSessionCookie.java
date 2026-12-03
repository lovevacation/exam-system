package com.lazy.examsystem.auth.web;

import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.auth.config.AuthProperties;
import com.lazy.examsystem.auth.service.AccountSessions;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

/** 只有使用浏览器凭据的写请求需要同源标记。 */
final class BrowserSessionCookie {
  private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");
  private final boolean secure;
  private final String name;

  BrowserSessionCookie(AuthProperties properties) {
    this.secure = properties.cookieSecure();
    this.name = secure ? "__Host-exam-session" : "exam-session-dev";
  }

  String authorization(HttpServletRequest request, String method) {
    String bearer = request.getHeader(HttpHeaders.AUTHORIZATION);
    return bearer != null ? bearer : browserAuthorization(request, method);
  }

  String browserAuthorization(HttpServletRequest request, String method) {
    var cookies = request.getCookies();
    if (cookies == null) return null;
    for (var cookie : cookies) {
      if (!name.equals(cookie.getName())) continue;
      if (!SAFE_METHODS.contains(method)) requireSameOriginWrite(request);
      return "Bearer " + cookie.getValue();
    }
    return null;
  }

  void requireSameOriginWrite(HttpServletRequest request) {
    String site = request.getHeader("Sec-Fetch-Site");
    // 自定义头要求跨源浏览器先通过预检。API 没有开放跨源凭据请求。
    require(
        "1".equals(request.getHeader("X-Exam-Browser"))
            && (site == null || site.equals("same-origin")),
        403,
        "浏览器写请求须来自同源页面");
  }

  boolean usesBearer(HttpServletRequest request) {
    return request.getHeader(HttpHeaders.AUTHORIZATION) != null;
  }

  ResponseCookie issue(AccountSessions.Ticket ticket) {
    long seconds = Math.max(1, Duration.between(Instant.now(), ticket.expiresAt()).toSeconds());
    return cookie(ticket.accessToken(), seconds);
  }

  ResponseCookie expire() {
    return cookie("", 0);
  }

  private ResponseCookie cookie(String value, long maxAge) {
    return ResponseCookie.from(name, value)
        .httpOnly(true)
        .secure(secure)
        .sameSite("Lax")
        .path("/")
        .maxAge(maxAge)
        .build();
  }
}
