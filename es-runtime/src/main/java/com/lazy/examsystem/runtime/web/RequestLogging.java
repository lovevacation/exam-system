package com.lazy.examsystem.runtime.web;

import com.lazy.examsystem.common.logging.RequestTrace;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

/** 在鉴权之前建立请求上下文，只记录已注册的接口模板和固定字段。 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestLogging extends OncePerRequestFilter {
  private static final Logger log = LoggerFactory.getLogger(RequestLogging.class);
  private static final String HEADER = "X-Request-Id";
  private static final Pattern ID = Pattern.compile(
      "[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");
  private static final Set<String> METHODS =
      Set.of("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE");

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
      FilterChain chain) throws ServletException, IOException {
    String incoming = request.getHeader(HEADER);
    String id = incoming != null && ID.matcher(incoming).matches()
        ? incoming : UUID.randomUUID().toString();
    response.setHeader(HEADER, id);
    long started = System.nanoTime();
    String failure = null;
    try (var trace = new RequestTrace(id)) {
      try {
        chain.doFilter(request, response);
      } catch (ServletException | IOException | RuntimeException e) {
        failure = e.getClass().getSimpleName();
        throw e;
      } finally {
        int status = failure == null ? response.getStatus() : 500;
        Object route = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        // 静态资源映射也可能设置模板，只有实际匹配的 MVC 方法可提供业务路由标签。
        boolean controller = request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE)
            instanceof org.springframework.web.method.HandlerMethod;
        var event = status >= 500 ? log.atError() : status >= 400 ? log.atWarn() : log.atInfo();
        event.addKeyValue("method", METHODS.contains(request.getMethod()) ? request.getMethod() : "OTHER")
            .addKeyValue("route", controller && route != null ? route.toString() : "unmatched")
            .addKeyValue("status", status)
            .addKeyValue("duration_ms", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
        if (failure != null) event.addKeyValue("error_type", failure);
        event.log("http_request");
      }
    }
  }
}
