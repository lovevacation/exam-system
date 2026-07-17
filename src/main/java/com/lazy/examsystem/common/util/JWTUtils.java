package com.lazy.examsystem.common.util;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.lazy.examsystem.common.exception.JWTIncreaseException;
import com.lazy.examsystem.mapper.AccountMapper;
import com.lazy.examsystem.pojo.entity.Account;
import com.lazy.examsystem.pojo.enums.TokenStatus;
import com.lazy.examsystem.pojo.runTime.AccountStatusRedis;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.concurrent.TimeUnit;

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

    public String generateToken(Long accountId, String username, String role, Long jwtVersion) {
        return JWT.create()
                .withClaim("accountId", accountId)
                .withClaim("username", username)
                .withClaim("role", role)
                .withClaim("jwtVersion", jwtVersion)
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

    public void recordAccountStatus(Account account) {
        AccountStatusRedis accountStatusRedis = AccountStatusRedis.builder()
                .username(account.getUsername())
                .jwtVersion(account.getJwtVersion())
                .role(account.getRole())
                .enabled(account.getEnabled())
                .institutionId(account.getInstitutionId())
                .build();
        redisTemplate.opsForHash().put(account.getId().toString(), "accountStatus", accountStatusRedis);
        redisTemplate.expire(account.getId().toString(), expirationHours, TimeUnit.HOURS);
    }

    public TokenStatus checkJWT(DecodedJWT decodedJWT) {
        // 1. JWT 声明 → jwt* 变量
        Long jwtAccountId = decodedJWT.getClaim("accountId").asLong();
        String jwtUsername = decodedJWT.getClaim("username").asString();
        String jwtRole = decodedJWT.getClaim("role").asString();
        Long jwtVersion = decodedJWT.getClaim("jwtVersion").asLong();

        // 2. 当前状态 → cur* 变量（优先 Redis，未命中则回源 DB）
        String curUsername;
        String curRole;
        Long curVersion;
        Boolean curEnabled;

        AccountStatusRedis cache = (AccountStatusRedis) redisTemplate.opsForHash().get(jwtAccountId.toString(), "accountStatus");

        if (cache != null) {
            curUsername = cache.getUsername();
            curRole = cache.getRole().name();
            curVersion = cache.getJwtVersion();
            curEnabled = cache.getEnabled();
        } else {
            Account account = accountMapper.selectById(jwtAccountId);
            if (account == null) {
                return TokenStatus.ACCOUNT_NOT_FOUND;
            }
            curUsername = account.getUsername();
            curRole = account.getRole().name();
            curVersion = account.getJwtVersion();
            curEnabled = account.getEnabled();
            this.recordAccountStatus(account);
        }
        // 3. 统一比对
        if (!jwtUsername.equals(curUsername)) return TokenStatus.ACCOUNT_NOT_FOUND;
        if (!jwtVersion.equals(curVersion)) return TokenStatus.VERSION_MISMATCH;
        if (!jwtRole.equals(curRole)) return TokenStatus.VERSION_MISMATCH;
        if (Boolean.FALSE.equals(curEnabled)) return TokenStatus.ACCOUNT_BANNED;

        return TokenStatus.VALID;
    }

    public void increaseJWT(Long accountId) {
        redisTemplate.opsForHash().delete(accountId.toString(), "accountStatus");
        int rows = accountMapper.increaseJWTVersionByAccountId(accountId);
        if (rows < 1) {
            throw new JWTIncreaseException("JWT版本递增失败, accountId=" + accountId);
        }
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            redisTemplate.opsForHash().delete(accountId.toString(), "accountStatus");
        }
    }

    public Long getAccountId(DecodedJWT jwt) {
        return jwt.getClaim("accountId").asLong();
    }

    public UserDetails getUserDetails(DecodedJWT jwt) {
        return User.withUsername(jwt.getClaim("username").asString())
                .roles(jwt.getClaim("role").asString())
                .password("")
                .build();
    }
}
