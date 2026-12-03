package com.lazy.examsystem.auth.service;

import static com.lazy.examsystem.common.DomainException.require;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lazy.examsystem.auth.config.AuthProperties;
import com.lazy.examsystem.auth.persistence.SessionAccountMapper;
import com.lazy.examsystem.common.DomainException;
import com.lazy.examsystem.persistence.OrgMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** 账号会话由 Redis 持有，账号版本由数据库维护。 */
@Service
@ConditionalOnExpression("'${exam.auth.mode}' == 'session' or '${exam.auth.mode}' == 'gateway'")
public class AccountSessions {
  private static final Duration STATUS_TTL = Duration.ofSeconds(10);
  // 计数与首次设置有效期由同一脚本执行，避免中途失败留下永久限流键。
  private static final DefaultRedisScript<Long> COUNT =
      new DefaultRedisScript<>(
          "local n=redis.call('INCR',KEYS[1]); if n==1 then redis.call('EXPIRE',KEYS[1],60) end;"
              + " return n",
          Long.class);
  // 切换机构时比较完整旧会话。并发退出或切换后，旧请求无法覆盖新状态或复活会话。
  private static final DefaultRedisScript<Long> REPLACE =
      new DefaultRedisScript<>(
          "if redis.call('GET',KEYS[1])~=ARGV[1] then return 0 end;"
              + " redis.call('SET',KEYS[1],ARGV[2],'KEEPTTL'); return 1",
          Long.class);
  // 慢查询回填时保留已经写入的更高版本，避免覆盖较新的账号状态。
  private static final DefaultRedisScript<Long> CACHE_STATUS =
      new DefaultRedisScript<>(
          "local x=redis.call('GET',KEYS[1]); if x and cjson.decode(x).version>tonumber(ARGV[3])"
              + " then return 0 end; redis.call('PSETEX',KEYS[1],ARGV[2],ARGV[1]); return 1",
          Long.class);
  private final SessionAccountMapper accounts;
  private final OrgMapper members;
  private final StringRedisTemplate redis;
  private final ObjectMapper json;
  private final PasswordEncoder passwords;
  private final SecureRandom random = new SecureRandom();
  private final String dummy;
  private final String prefix;
  private final Duration lifetime;
  private final int ipLimit;
  private final TransactionTemplate transactions;

  public AccountSessions(
      SessionAccountMapper accounts,
      OrgMapper members,
      StringRedisTemplate redis,
      ObjectMapper json,
      PasswordEncoder passwords,
      TransactionTemplate transactions,
      AuthProperties properties) {
    long seconds = properties.sessionSeconds();
    int ipLimit = properties.ipAttemptsPerMinute();
    if (seconds < 1 || seconds > 86400 || ipLimit < 1)
      throw new IllegalArgumentException("Invalid session duration");
    this.accounts = accounts;
    this.members = members;
    this.redis = redis;
    this.json = json;
    this.passwords = passwords;
    this.transactions = transactions;
    this.dummy = passwords.encode(UUID.randomUUID().toString());
    this.prefix = properties.redisPrefix();
    this.lifetime = Duration.ofSeconds(seconds);
    this.ipLimit = ipLimit;
  }

  public record Session(
      String accountId, long authVersion, Instant expiresAt, String orgId, String memberId) {}

  record AccountState(boolean active, long version, long expiresAtMs) {}

  public record Ticket(String tokenType, String accessToken, Instant expiresAt, String accountId) {}

  private record Verified(String key, String raw, Session session) {}

  static DomainException unauthorized() {
    return new DomainException(401, "账号、密码或会话无效");
  }

  private <T> T io(Supplier<T> call) {
    try {
      return call.get();
    } catch (DataAccessException e) {
      throw new DomainException(503, "登录服务暂不可用");
    }
  }

  private String encode(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (java.io.IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private <T> T decode(String raw, Class<T> type) {
    try {
      return json.readValue(raw, type);
    } catch (java.io.IOException e) {
      throw new DomainException(503, "登录状态暂不可用");
    }
  }

  private static String hash(String value) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private static boolean validPassword(String value) {
    return value != null && !value.isEmpty() && value.getBytes(StandardCharsets.UTF_8).length <= 72;
  }

  private String tokenKey(String authorization) {
    if (authorization == null || !authorization.matches("(?i:Bearer) [A-Za-z0-9_-]{43}"))
      throw unauthorized();
    return prefix + "session:" + hash(authorization.substring(7));
  }

  public Ticket login(String login, String password, String source) {
    require(
        login != null && !login.isBlank() && login.length() <= 200 && validPassword(password),
        400,
        "登录字段不合法");
    long address = io(() -> redis.execute(COUNT, List.of(prefix + "rate:ip:" + hash(source))));
    long name =
        io(
            () ->
                redis.execute(
                    COUNT, List.of(prefix + "rate:name:" + hash(login.toLowerCase(Locale.ROOT)))));
    require(name <= 12 && address <= ipLimit, 429, "登录尝试过多，请稍后再试");
    var a = accounts.credentials(login);
    // 未知账号也执行同成本的 BCrypt 校验，减少耗时差异暴露账号是否存在。
    boolean correct = passwords.matches(password, a == null ? dummy : a.passwordHash());
    if (a == null || !a.active() || !correct) throw unauthorized();
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    var end = Instant.now().plus(lifetime);
    // 会话必须绑定实际校验过的密码版本。并发改密后，该旧版本不能代表新密码。
    var session = new Session(a.id(), a.authVersion(), end, null, null);
    require(
        Boolean.TRUE.equals(
            io(
                () ->
                    redis
                        .opsForValue()
                        .setIfAbsent(
                            prefix + "session:" + hash(token), encode(session), lifetime))),
        503,
        "无法创建会话");
    return new Ticket("Bearer", token, end, a.id());
  }

  public Session authenticate(String authorization) {
    return verify(authorization).session();
  }

  private Verified verify(String authorization) {
    String key = tokenKey(authorization);
    String raw = io(() -> redis.opsForValue().get(key));
    // 缺少 Redis 会话表示登录凭据已失效，直接结束认证。
    if (raw == null) throw unauthorized();
    Session s = decode(raw, Session.class);
    if (!Instant.now().isBefore(s.expiresAt())) throw unauthorized();
    String accountKey = prefix + "account:" + s.accountId();
    String cached = io(() -> redis.opsForValue().get(accountKey));
    var state = cached == null ? null : decode(cached, AccountState.class);
    if (state == null
        || state.expiresAtMs() <= System.currentTimeMillis()
        || state.version() < s.authVersion()) {
      // 回源查询耗时占用缓存期限，防止慢读回填旧值后重新获得完整有效期。
      long end = System.currentTimeMillis() + STATUS_TTL.toMillis();
      var account = accounts.status(s.accountId());
      if (account == null) throw unauthorized();
      long remaining = end - System.currentTimeMillis();
      require(remaining > 0, 503, "账号状态读取超时");
      state = new AccountState(account.active(), account.authVersion(), end);
      String encoded = encode(state);
      Long accepted =
          io(
              () ->
                  redis.execute(
                      CACHE_STATUS,
                      List.of(accountKey),
                      encoded,
                      Long.toString(remaining),
                      Long.toString(account.authVersion())));
      if (!Long.valueOf(1).equals(accepted)) throw unauthorized();
    }
    if (!state.active() || state.version() != s.authVersion()) throw unauthorized();
    return new Verified(key, raw, s);
  }

  public Session select(String authorization, String org) {
    var v = verify(authorization);
    var member = members.activeMember(org, v.session().accountId());
    require(member != null, 403, "需要有效机构成员身份");
    return setOrganization(v, org, member.id());
  }

  public Session clearOrganization(String authorization) {
    return setOrganization(verify(authorization), null, null);
  }

  private Session setOrganization(Verified v, String org, String member) {
    var s = v.session();
    var next = new Session(s.accountId(), s.authVersion(), s.expiresAt(), org, member);
    require(
        Long.valueOf(1)
            .equals(io(() -> redis.execute(REPLACE, List.of(v.key()), v.raw(), encode(next)))),
        409,
        "会话已变化");
    return next;
  }

  public void logout(String authorization) {
    if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7))
      throw unauthorized();
    if (authorization.matches("(?i:Bearer) [A-Za-z0-9_-]{43}"))
      io(() -> redis.delete(tokenKey(authorization)));
  }

  public void logoutAll(String authorization) {
    var s = verify(authorization).session();
    mutate(s, () -> accounts.advance(s.accountId(), s.authVersion()), authorization);
  }

  public void changePassword(String authorization, String current, String next) {
    require(validPassword(current) && validPassword(next) && next.length() >= 12, 400, "密码长度不合法");
    var s = verify(authorization).session();
    var row = accounts.account(s.accountId());
    if (row == null
        || !row.active()
        || row.authVersion() != s.authVersion()
        || !passwords.matches(current, row.passwordHash())) throw unauthorized();
    String hash = passwords.encode(next);
    mutate(s, () -> accounts.changePassword(s.accountId(), s.authVersion(), hash), authorization);
  }

  /** 版本更新和失效任务同事务提交，提交后清理账号缓存。 */
  private void mutate(Session s, Supplier<Integer> update, String authorization) {
    String key = prefix + "account:" + s.accountId();
    io(() -> redis.delete(key));
    String id = UUID.randomUUID().toString();
    transactions.executeWithoutResult(
        status -> {
          require(update.get() == 1, 409, "账号状态已变化");
          accounts.enqueue(id, s.accountId());
        });
    try {
      redis.delete(List.of(key, tokenKey(authorization)));
      accounts.acknowledge(id);
    } catch (DataAccessException ex) {
      // The database update has committed; the scheduled retry and cache expiry finish
      // invalidation.
    }
  }

  @Scheduled(fixedDelay = 5000)
  public void invalidatePending() {
    for (var pending : accounts.pending()) {
      try {
        redis.delete(prefix + "account:" + pending.accountId());
        accounts.acknowledge(pending.id());
      } catch (DataAccessException ex) {
        break;
      }
    }
  }
}
