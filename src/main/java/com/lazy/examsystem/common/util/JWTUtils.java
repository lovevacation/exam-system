package com.lazy.examsystem.common.util;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.lazy.examsystem.mapper.AccountMapper;
import com.lazy.examsystem.pojo.dto.AccountStatusRedis;
import com.lazy.examsystem.pojo.entity.Account;
import com.lazy.examsystem.pojo.enums.TokenStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.concurrent.TimeUnit;

import static com.lazy.examsystem.common.util.JsonUtils.fromJson;

@Component
public class JWTUtils {
    private final int expirationHours;
    private final StringRedisTemplate redisTemplate;
    private final JWTVerifier jwtVerifier;
    private final Algorithm algorithm;
    private final AccountMapper accountMapper;

    public JWTUtils(@Value("${jwt.expiration-hours}") int expirationHours, @Value("${jwt.secret}") String secret, StringRedisTemplate stringRedisTemplate, AccountMapper accountMapper) {
        this.expirationHours = expirationHours;
        this.redisTemplate = stringRedisTemplate;
        this.algorithm = Algorithm.HMAC256(secret);
        this.jwtVerifier = JWT.require(algorithm).build();
        this.accountMapper = accountMapper;
    }
    private String convertToken(String headerToken) {
        if(headerToken == null||!headerToken.startsWith("Bearer ")) {
            return null;
        }
        return headerToken.substring(7);
    }
    private Date generateExpirationDate() {
        return new Date(System.currentTimeMillis() + (long) expirationHours * 60 * 60 * 1000);
    }
    public String generateToken(Long accountId,String username,String role,Long jwtVersion) {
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
        if(token==null) {
            return null;
        }
        try {
            return jwtVerifier.verify(token);
        } catch (Exception e) {
            return null;
        }
    }
    public void recordAccountStatus(Account account) {
        AccountStatusRedis accountStatusRedis=AccountStatusRedis.builder()
                .username(account.getUsername())
                .jwtVersion(account.getJwtVersion())
                .role(account.getRole())
                .isEnabled(account.getEnabled())
                .build();
        redisTemplate.opsForHash().put(account.getId().toString(),"accountStatus", JsonUtils.toJson(accountStatusRedis));
        redisTemplate.expire(account.getId().toString(), expirationHours, TimeUnit.HOURS);
    }
    public TokenStatus checkJWT(DecodedJWT decodedJWT) {
        // 1. JWT 声明 → jwt* 变量
        String jwtAccountId = decodedJWT.getClaim("accountId").asString();
        String jwtUsername  = decodedJWT.getClaim("username").asString();
        String jwtRole      = decodedJWT.getClaim("role").asString();
        Long   jwtVersion   = decodedJWT.getClaim("jwtVersion").asLong();

        // 2. 当前状态 → cur* 变量（优先 Redis，未命中则回源 DB）
        String  curUsername;
        String  curRole;
        Long    curVersion;
        Boolean curEnabled;

        String json = (String) redisTemplate.opsForHash().get(jwtAccountId, "accountStatus");
        AccountStatusRedis cache = json != null ? fromJson(json, AccountStatusRedis.class) : null;

        if (cache != null) {
            curUsername = cache.getUsername();
            curRole     = cache.getRole().name();
            curVersion  = cache.getJwtVersion();
            curEnabled  = cache.getIsEnabled();
        } else {
            Account account = accountMapper.selectById(Long.parseLong(jwtAccountId));
            if (account == null) {
                return TokenStatus.ACCOUNT_NOT_FOUND;
            }
            curUsername = account.getUsername();
            curRole     = account.getRole().name();
            curVersion  = account.getJwtVersion();
            curEnabled  = account.getEnabled();
        }

        // 3. 统一比对
        if (!jwtUsername.equals(curUsername))  return TokenStatus.ACCOUNT_NOT_FOUND;
        if (!jwtVersion.equals(curVersion))    return TokenStatus.VERSION_MISMATCH;
        if (!jwtRole.equals(curRole))          return TokenStatus.VERSION_MISMATCH;
        if (Boolean.FALSE.equals(curEnabled))  return TokenStatus.ACCOUNT_BANNED;

        return TokenStatus.VALID;
    }
    public Boolean increaseJWT(Long accountId) {
        redisTemplate.opsForHash().delete(accountId.toString(), "accountStatus");
        int rows = accountMapper.increaseJWTVersionByAccountId(accountId);
        if(rows<1) {
            return false;
        }
        try {
            Thread.sleep(500);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        finally {
            redisTemplate.opsForHash().delete(accountId.toString(),"accountStatus");
        }
        return true;
    }

    public Long getAccountId(DecodedJWT jwt) {
        return jwt.getClaim("accountId").asLong();
    }

    public UserDetails getUserDetails(DecodedJWT jwt) {
        return User.withUsername(jwt.getClaim("username").asString())
                .roles(jwt.getClaim("role").asString())
                .build();
    }
}
