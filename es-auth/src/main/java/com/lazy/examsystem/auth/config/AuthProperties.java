package com.lazy.examsystem.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 认证组件共享的运行配置。默认值由 application.yaml 提供。 */
@ConfigurationProperties(prefix = "exam.auth")
public record AuthProperties(
    String mode,
    String audience,
    String publicKey,
    String privateKey,
    String redisPrefix,
    long sessionSeconds,
    int ipAttemptsPerMinute,
    boolean cookieSecure) {

  @Override
  public String toString() {
    return "AuthProperties[mode=" + mode + ", audience=" + audience + "]";
  }
}
