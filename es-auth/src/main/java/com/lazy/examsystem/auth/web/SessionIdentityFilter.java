package com.lazy.examsystem.auth.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lazy.examsystem.auth.config.AuthProperties;
import com.lazy.examsystem.auth.service.AccountSessions;
import com.lazy.examsystem.auth.service.GatewayIdentity;
import com.lazy.examsystem.auth.service.SessionAccounts;
import com.lazy.examsystem.common.DomainException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UriUtils;

/** 把已认证账号写入 Spring Security，并复核机构路径与成员绑定。 */
public final class SessionIdentityFilter extends OncePerRequestFilter {
  private static final Pattern ORGANIZATION = Pattern.compile("^/api/organizations/([^/]+)(?:/|$)");
  private final AccountSessions sessions;
  private final GatewayIdentity gateway;
  private final SessionAccounts accounts;
  private final ObjectMapper json;
  private final BrowserSessionCookie browser;

  public SessionIdentityFilter(
      AccountSessions sessions,
      GatewayIdentity gateway,
      SessionAccounts accounts,
      ObjectMapper json,
      AuthProperties properties) {
    this.sessions = sessions;
    this.gateway = gateway;
    this.accounts = accounts;
    this.json = json;
    this.browser = new BrowserSessionCookie(properties);
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    String path = request.getRequestURI();
    return path.startsWith("/api/auth/") || path.equals("/internal/auth/verify");
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest req, HttpServletResponse res, FilterChain chain)
      throws ServletException, IOException {
    try {
      String header =
          gateway != null
              ? req.getHeader(GatewayIdentity.HEADER)
              : req.getRequestURI().startsWith("/api/public/platform/resources")
                  ? req.getHeader("Authorization")
                  : browser.authorization(req, req.getMethod());
      if (header != null) {
        String actor, org, member;
        GatewayIdentity.Identity identity = null;
        if (gateway == null) {
          var s = sessions.authenticate(header);
          actor = s.accountId();
          org = s.orgId();
          member = s.memberId();
        } else {
          String uri =
              req.getRequestURI()
                  + (req.getQueryString() == null ? "" : "?" + req.getQueryString());
          identity = gateway.verify(header, req.getMethod(), uri);
          actor = identity.accountId();
          org = identity.orgId();
          member = identity.memberId();
        }
        // 机构业务路径绑定当前会话选中的机构。对外资料的路径前缀独立，只要求登录。
        var context =
            ORGANIZATION.matcher(UriUtils.decode(req.getRequestURI(), StandardCharsets.UTF_8));
        if (context.find()) accounts.requireBinding(context.group(1), org, member, actor);
        var authentication =
            UsernamePasswordAuthenticationToken.authenticated(actor, null, List.of());
        authentication.setDetails(identity);
        SecurityContextHolder.getContext().setAuthentication(authentication);
      }
    } catch (DomainException ex) {
      SecurityContextHolder.clearContext();
      res.setStatus(ex.status());
      res.setContentType(MediaType.APPLICATION_JSON_VALUE);
      json.writeValue(res.getOutputStream(), Map.of("message", ex.getMessage()));
      return;
    }
    chain.doFilter(req, res);
  }
}
