package com.lazy.examsystem.identity.cache;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 可回源的 Redis 读取缓存配置，与账号会话独立。 */
@ConfigurationProperties(prefix = "exam.cache")
public record RedisCacheProperties(boolean enabled, int maxEntryBytes, String prefix) {}
