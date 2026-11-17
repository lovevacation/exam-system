package com.lazy.examsystem.auth;

import static org.springframework.security.config.Customizer.withDefaults;

import com.lazy.examsystem.persistence.OrgMapper;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {
  @Bean
  PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
  }

  @Bean
  UserDetailsService users(OrgMapper mapper) {
    return login -> {
      var a = mapper.accountByLogin(login);
      if (a == null) throw new UsernameNotFoundException("账号不存在");
      return User.withUsername(a.id())
          .password(a.passwordHash())
          .disabled(!a.active())
          .roles(a.platformAdmin() ? "PLATFORM_ADMIN" : "USER")
          .build();
    };
  }

  @Bean
  SecurityFilterChain security(HttpSecurity http) throws Exception {
    // Stateless HTTP Basic API: no browser cookies/session authentication. Use TLS outside
    // localhost.
    return http.csrf(c -> c.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            a ->
                a.requestMatchers(
                        HttpMethod.GET,
                        "/api/public/organizations/*/spaces",
                        "/api/public/organizations/*/spaces/*",
                        "/api/public/organizations/*/spaces/*/directories",
                        "/api/public/organizations/*/spaces/*/references",
                        "/api/public/organizations/*/spaces/*/questions",
                        "/api/public/organizations/*/spaces/*/questions/**")
                    .permitAll()
                    .anyRequest()
                    .authenticated())
        .httpBasic(withDefaults())
        .build();
  }
}
