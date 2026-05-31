package com.lazy.examsystem.common.util;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.lazy.examsystem.mapper.AccountMapper;
import com.lazy.examsystem.pojo.dto.AccountStatusRedis;
import com.lazy.examsystem.pojo.entity.Account;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.concurrent.TimeUnit;

@Component
public class JWTUtils {
    private final int expirationHours;
    private final StringRedisTemplate stringRedisTemplate;
    private final JWTVerifier jwtVerifier;
    private final Algorithm algorithm;
    private final AccountMapper accountMapper;

    public JWTUtils(@Value("${jwt.expiration-hours}") int expirationHours, @Value("${jwt.secret}") String secret, StringRedisTemplate stringRedisTemplate, AccountMapper accountMapper) {
        this.expirationHours = expirationHours;
        this.stringRedisTemplate = stringRedisTemplate;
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
        if(token==null||!token.startsWith("Bearer ")) {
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
                .jwtVersion(account.getJwtVersion())
                .role(account.getRole())
                .isEnabled(account.getEnabled())
                .build();
        stringRedisTemplate.opsForHash().put(account.getId().toString(),"accountStatus", accountStatusRedis);
        stringRedisTemplate.expire(account.getId().toString(), expirationHours, TimeUnit.HOURS);
    }
    public Boolean checkJWT(DecodedJWT decodedJWT) {
        String username = decodedJWT.getClaim("username").asString();
        String role = decodedJWT.getClaim("role").asString();
        String jwtVersion = decodedJWT.getClaim("jwtVersion").asString();
        String accountId = decodedJWT.getClaim("accountId").asString();
        AccountStatusRedis accountStatusRedis= (AccountStatusRedis) stringRedisTemplate.opsForHash().get(accountId,"accountStatus");
        if(accountStatusRedis==null) {
            Account account=accountMapper.selectById(Long.parseLong(accountId));
            if(account==null) {
                return false;
            }
            recordAccountStatus(account);
            return account.getJwtVersion().toString().equals(jwtVersion)&&account.getRole().name().equals(role)&&account.getEnabled();
        } else {
            return accountStatusRedis.getJwtVersion().toString().equals(jwtVersion)&&accountStatusRedis.getRole().name().equals(role)&&accountStatusRedis.getIsEnabled();
        }
    }
    public Boolean increaseJWT(Long accountId) {
        Account account=accountMapper.selectById(accountId);
        if(account==null) {
            return false;
        }
        account.setJwtVersion(account.getJwtVersion()+1);
        int rows=accountMapper.updateById(account);
        if(rows>0) {
            recordAccountStatus(account);
            return true;
        } else {
            return false;
        }

    }
}
