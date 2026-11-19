package com.lazy.examsystem.identity;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** 读缓存只保存有界且可回源的数据。Redis 不可用时回退到调用方的数据源。 */
@Component
public class RedisReadCache {
  private static final Logger log = LoggerFactory.getLogger(RedisReadCache.class);
  private final ObjectProvider<StringRedisTemplate> redis;
  private final ObjectMapper json;
  private final boolean enabled;
  private final int maxBytes;
  private final String prefix;
  private volatile long retryAfter;

  public RedisReadCache(
      ObjectProvider<StringRedisTemplate> redis,
      ObjectMapper json,
      @Value("${exam.cache.enabled:false}") boolean enabled,
      @Value("${exam.cache.max-entry-bytes:131072}") int maxBytes,
      @Value("${exam.cache.prefix:exam:read:v1:}") String prefix) {
    this.redis = redis;
    this.json = json;
    this.enabled = enabled;
    this.maxBytes = maxBytes;
    this.prefix = prefix;
  }

  public boolean enabled() {
    return enabled;
  }

  public <T> T read(String key, Class<T> type, Supplier<T> loader, Duration ttl) {
    return read(key, type, loader, ttl, () -> true);
  }

  public <T> T read(
      String key, Class<T> type, Supplier<T> loader, Duration ttl, BooleanSupplier canStore) {
    if (!enabled
        || ttl.isZero()
        || ttl.isNegative()
        || (retryAfter != 0 && System.nanoTime() - retryAfter < 0)) return loader.get();
    var client = redis.getIfAvailable();
    if (client == null) return loader.get();
    try {
      String cached = client.opsForValue().get(prefix + key);
      if (cached != null) {
        try {
          return json.readValue(cached, type);
        } catch (JsonProcessingException e) {
          log.warn("Ignored unreadable Redis cache entry");
        }
      }
    } catch (DataAccessException e) {
      unavailable();
      return loader.get();
    }
    T value = loader.get();
    // 版本化调用方可拒绝回填，确保新数据不会写进旧版本的键。
    if (!canStore.getAsBoolean()) return value;
    try {
      byte[] bytes = json.writeValueAsBytes(value);
      if (bytes.length <= maxBytes)
        client
            .opsForValue()
            .setIfAbsent(
                prefix + key, new String(bytes, java.nio.charset.StandardCharsets.UTF_8), ttl);
    } catch (DataAccessException e) {
      unavailable();
    } catch (JsonProcessingException e) {
      log.warn("Redis cache value could not be encoded");
    }
    return value;
  }

  private void unavailable() {
    retryAfter = System.nanoTime() + Duration.ofSeconds(5).toNanos();
    log.warn("Redis cache unavailable, using database reads");
  }
}
