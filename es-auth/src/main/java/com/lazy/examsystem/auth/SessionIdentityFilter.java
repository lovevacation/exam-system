package com.lazy.examsystem.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lazy.examsystem.common.DomainException;
import com.lazy.examsystem.persistence.OrgMapper;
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
final class SessionIdentityFilter extends OncePerRequestFilter {
  private static final Pattern ORGANIZATION = Pattern.compile("^/api/organizations/([^/]+)(?:/|$)");
  private final AccountSessions sessions;
  private final GatewayIdentity gateway;
  private final OrgMapper orgs;
  private final ObjectMapper json;
  private final BrowserSessionCookie browser;

  SessionIdentityFilter(
      AccountSessions sessions,
      GatewayIdentity gateway,
      OrgMapper orgs,
      ObjectMapper json,
      AuthProperties properties) {
    this.sessions = sessions;
    this.gateway = gateway;
    this.orgs = orgs;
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
              : req.getRequestURI().startsWith("/api/public/")
                  ? req.getHeader("Authorization")
                  : browser.authorization(req, req.getMethod());
      if (header != null) {
        String actor, org, member;
        if (gateway == null) {
          var s = sessions.verify(header).session();
          actor = s.accountId();
          org = s.orgId();
          member = s.memberId();
        } else {
          String uri =
              req.getRequestURI()
                  + (req.getQueryString() == null ? "" : "?" + req.getQueryString());
          var id = gateway.verify(header, req.getMethod(), uri);
          actor = id.accountId();
          org = id.orgId();
          member = id.memberId();
        }
        var context =
            ORGANIZATION.matcher(UriUtils.decode(req.getRequestURI(), StandardCharsets.UTF_8));
        if (context.find()) {
          if (!context.group(1).equals(org) || member == null)
            throw new DomainException(403, "请先选择对应机构");
          // 同一账号解绑后可能在该机构绑定新成员。旧会话对应的 memberId 必须仍然匹配。
          var current = orgs.activeMember(org, actor);
          if (current == null || !member.equals(current.id()))
            throw new DomainException(403, "机构成员绑定已变化");
        }
        SecurityContextHolder.getContext()
            .setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(actor, null, List.of()));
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
