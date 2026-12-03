package com.lazy.examsystem.auth.config;

import static org.springframework.security.config.Customizer.withDefaults;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lazy.examsystem.auth.service.AccountSessions;
import com.lazy.examsystem.auth.service.GatewayIdentity;
import com.lazy.examsystem.auth.service.SessionAccounts;
import com.lazy.examsystem.auth.web.SessionIdentityFilter;
import com.lazy.examsystem.identity.GatewayAuthenticatedAccount;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

/** 按部署模式配置认证过滤链及公开入口。 */
@Configuration
@EnableConfigurationProperties(AuthProperties.class)
@org.springframework.scheduling.annotation.EnableScheduling
public class SecurityConfig {
  @Bean
  GatewayAuthenticatedAccount gatewayAuthenticatedAccount() {
    return accountId -> {
      var authentication = SecurityContextHolder.getContext().getAuthentication();
      return authentication != null
          && authentication.isAuthenticated()
          && authentication.getDetails() instanceof GatewayIdentity.Identity identity
          && identity.accountId().equals(accountId);
    };
  }

  @Bean
  PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
  }

  @Bean
  SecurityFilterChain security(
      HttpSecurity http,
      SessionAccounts accounts,
      ObjectMapper json,
      ObjectProvider<AccountSessions> sessionProvider,
      ObjectProvider<GatewayIdentity> gatewayProvider,
      AuthProperties properties)
      throws Exception {
    String mode = properties.mode();
    boolean basic = mode.equals("basic"),
        session = mode.equals("session"),
        gateway = mode.equals("gateway");
    if (!basic && !session && !gateway && !mode.equals("upstream"))
      throw new IllegalArgumentException("Unknown authentication mode");
    http.csrf(c -> c.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            a -> {
              if (session || gateway) {
                a.requestMatchers(
                        HttpMethod.POST,
                        "/api/auth/login",
                        "/api/auth/browser-login",
                        "/api/auth/logout",
                        "/api/auth/logout-all")
                    .permitAll()
                    .requestMatchers(
                        HttpMethod.GET, "/api/auth/session", "/api/auth/browser-session")
                    .permitAll()
                    .requestMatchers(HttpMethod.PUT, "/api/auth/organization", "/api/auth/password")
                    .permitAll()
                    .requestMatchers(HttpMethod.DELETE, "/api/auth/organization")
                    .permitAll();
              }
              if (gateway) a.requestMatchers(HttpMethod.GET, "/internal/auth/verify").permitAll();
              a.requestMatchers(
                      HttpMethod.GET,
                      "/api/public/platform/resources",
                      "/api/public/platform/resources/*",
                      "/api/public/platform/resources/*/attachment")
                  .permitAll()
                  .anyRequest()
                  .authenticated();
            });
    // 每个部署模式只启用对应的认证入口，避免业务端口把外部 Bearer 当成网关凭据。
    if (basic) http.httpBasic(withDefaults());
    else
      http.exceptionHandling(
              ex -> ex.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
          .addFilterBefore(
              new SessionIdentityFilter(
                  sessionProvider.getIfAvailable(),
                  gatewayProvider.getIfAvailable(),
                  accounts,
                  json,
                  properties),
              AnonymousAuthenticationFilter.class);
    return http.build();
  }
}
