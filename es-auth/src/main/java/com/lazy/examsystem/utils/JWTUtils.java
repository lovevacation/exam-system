package com.lazy.examsystem.utils;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.lazy.examsystem.common.constparams.Const;
import com.lazy.examsystem.pojo.enums.TokenStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.concurrent.TimeUnit;

@Component
@Slf4j
public class JWTUtils {
    private final int expirationHours;
    private final RedisTemplate<String, Object> redisTemplate;
    private final JWTVerifier jwtVerifier;
    private final Algorithm algorithm;


    public JWTUtils(@Value("${jwt.expiration-hours}") int expirationHours, @Value("${jwt.secret}") String secret, RedisTemplate<String, Object> RedisTemplate) {
        this.expirationHours = expirationHours;
        this.redisTemplate = RedisTemplate;
        this.algorithm = Algorithm.HMAC256(secret);
        this.jwtVerifier = JWT.require(algorithm).build();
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

    public String generateToken(Long accountId,Long jwtVersion) {
        return JWT.create()
                .withClaim("accountId", accountId)
                .withClaim("jwtVersion", jwtVersion)
                .withExpiresAt(generateExpirationDate())
                .sign(algorithm);
    }
    public String switchToken(Long accountId,Long jwtVersion,Long profileId,Long institutionId)
    {
        return JWT.create()
                .withClaim("accountId", accountId)
                .withClaim("jwtVersion", jwtVersion)
                .withClaim("profileId",profileId)
                .withClaim("institutionId",institutionId )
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
        Long jwtAccountId = this.getAccountId(decodedJWT);
        Long jwtVersion = this.getJwtVersion(decodedJWT);

        String cached = (String) redisTemplate.opsForValue().get(Const.JWT_VERSION_KEY_PREFIX + jwtAccountId);
        if (cached != null) {
            if (!jwtVersion.equals(Long.parseLong(cached))) return TokenStatus.VERSION_MISMATCH;
            return TokenStatus.VALID;
        }
        return TokenStatus.ACCOUNT_NOT_FOUND;
    }
    public Boolean increaseJWT(Long accountId)
    {
        redisTemplate.opsForValue().increment(Const.JWT_VERSION_KEY_PREFIX + accountId, 1);
        return true;
    }

    public Long getAccountId(DecodedJWT jwt) {
        return jwt.getClaim("accountId").asLong();
    }
    public Long getProfileId(DecodedJWT jwt) {
        return jwt.getClaim("profileId").asLong();
    }
    public Long getJwtVersion(DecodedJWT jwt) {
        return jwt.getClaim("jwtVersion").asLong();
    }
    public Long getInstitutionId(DecodedJWT jwt) {
        return jwt.getClaim("institutionId").asLong();
    }
}
