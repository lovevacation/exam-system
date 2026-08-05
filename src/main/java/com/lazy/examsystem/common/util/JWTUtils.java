package com.lazy.examsystem.common.util;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.lazy.examsystem.common.constparams.Const;
import com.lazy.examsystem.common.exception.JWTIncreaseException;
import com.lazy.examsystem.mapper.AccountMapper;
import com.lazy.examsystem.pojo.entity.Account;
import com.lazy.examsystem.pojo.enums.TokenStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
public class JWTUtils {
    private final int expirationHours;
    private final RedisTemplate<String, Object> redisTemplate;
    private final JWTVerifier jwtVerifier;
    private final Algorithm algorithm;

    private final AccountMapper accountMapper;

    public JWTUtils(@Value("${jwt.expiration-hours}") int expirationHours, @Value("${jwt.secret}") String secret, RedisTemplate<String, Object> RedisTemplate, AccountMapper accountMapper) {
        this.expirationHours = expirationHours;
        this.redisTemplate = RedisTemplate;
        this.algorithm = Algorithm.HMAC256(secret);
        this.jwtVerifier = JWT.require(algorithm).build();
        this.accountMapper = accountMapper;
    }

    private String convertToken(String headerToken) {
        if (headerToken == null || !headerToken.startsWith("Bearer ")) {
            return null;
        }
        return headerToken.substring(7);
    }

    private Date generateExpirationDate() {
        return new Date(System.currentTimeMillis() + (long) expirationHours * 60 * 60 * 1000);
    }

    public String generateToken(Long accountId, String username, Long jwtVersion,
            Long profileId, Long institutionId, List<Long> roleIds) {
        return JWT.create()
                .withClaim("accountId", accountId)
                .withClaim("username", username)
                .withClaim("jwtVersion", jwtVersion)
                .withClaim("profileId", profileId)
                .withClaim("institutionId", institutionId)
                .withClaim("roleIds", roleIds)
                .withExpiresAt(generateExpirationDate())
                .sign(algorithm);
    }

    public DecodedJWT verifyHeaderToken(String headerToken) {
        String token = convertToken(headerToken);
        if (token == null) {
            return null;
        }
        try {
            return jwtVerifier.verify(token);
        } catch (Exception e) {
            return null;
        }
    }

    public void recordVersion(Long accountId, Long version) {
        redisTemplate.opsForValue().set(Const.JWT_VERSION_KEY_PREFIX + accountId, String.valueOf(version),
                expirationHours, TimeUnit.HOURS);
    }

    public TokenStatus checkJWT(DecodedJWT decodedJWT) {
        Long jwtAccountId = decodedJWT.getClaim("accountId").asLong();
        Long jwtVersion = decodedJWT.getClaim("jwtVersion").asLong();

        String cached = (String) redisTemplate.opsForValue().get(Const.JWT_VERSION_KEY_PREFIX + jwtAccountId);
        if (cached != null) {
            if (!jwtVersion.equals(Long.parseLong(cached))) return TokenStatus.VERSION_MISMATCH;
            return TokenStatus.VALID;
        }

        Account account = accountMapper.selectById(jwtAccountId);
        if (account == null) return TokenStatus.ACCOUNT_NOT_FOUND;
        if (Boolean.FALSE.equals(account.getEnabled())) return TokenStatus.ACCOUNT_BANNED;
        if (!jwtVersion.equals(account.getJwtVersion())) return TokenStatus.VERSION_MISMATCH;

        recordVersion(jwtAccountId, account.getJwtVersion());
        return TokenStatus.VALID;
    }

    // TODO: 改为消息队列通知权限变更
    public void increaseJWT(Long accountId) {
        redisTemplate.delete(Const.JWT_VERSION_KEY_PREFIX + accountId);
        int rows = accountMapper.increaseJWTVersionByAccountId(accountId);
        if (rows < 1) {
            throw new JWTIncreaseException("JWT版本递增失败, accountId=" + accountId);
        }
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            redisTemplate.delete(Const.JWT_VERSION_KEY_PREFIX + accountId);
        }
    }

    public Long getAccountId(DecodedJWT jwt) {
        return jwt.getClaim("accountId").asLong();
    }

    public UserDetails getUserDetails(DecodedJWT jwt) {
        List<Long> roleIds = jwt.getClaim("roleIds").asList(Long.class);
        return User.withUsername(jwt.getClaim("username").asString())
                .password("")
                .authorities(resolvePermissions(roleIds).stream()
                        .map(SimpleGrantedAuthority::new).toList())
                .build();
    }

    public List<String> resolvePermissions(List<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) return List.of();
        try {
            java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>();
            for (Long roleId : roleIds) {
                java.util.Set<Object> perms = redisTemplate.opsForSet().members(Const.ROLE_PERMS_KEY_PREFIX + roleId);
                if (perms != null) perms.forEach(p -> all.add((String) p));
            }
            return List.copyOf(all);
        } catch (Exception e) {
            log.warn("Redis 不可用，权限降级为空", e);
            return List.of();
        }
    }

    public void cacheRolePermissions(Long roleId, List<String> permissions) {
        redisTemplate.delete(Const.ROLE_PERMS_KEY_PREFIX + roleId);
        permissions.forEach(p -> redisTemplate.opsForSet().add(Const.ROLE_PERMS_KEY_PREFIX + roleId, p));
    }

    public void evictRolePermissions(Long roleId) {
        redisTemplate.delete(Const.ROLE_PERMS_KEY_PREFIX + roleId);
    }
}
