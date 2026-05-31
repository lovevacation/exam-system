package com.lazy.examsystem.common.util;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.Claim;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.lazy.examsystem.common.constparams.Const;
import com.lazy.examsystem.security.jwt.JwtAuthenticationFilter;
import jakarta.validation.constraints.Max;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
public class JwtUtils {
    private final int expirationHours;
    private final StringRedisTemplate stringRedisTemplate;
    private final JWTVerifier jwtVerifier;
    private final Algorithm algorithm;
    public JwtUtils(@Value("${jwt.expiration-hours}") int expirationHours, @Value("${jwt.secret}") String secret, StringRedisTemplate stringRedisTemplate) {
        this.expirationHours = expirationHours;
        this.stringRedisTemplate = stringRedisTemplate;
        this.algorithm = Algorithm.HMAC256(secret);
        this.jwtVerifier = JWT.require(algorithm).build();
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
    public String generateToken(Long accountId, UserDetails userDetails) {
        return JWT.create()
                .withJWTId(UUID.randomUUID().toString())
                .withClaim("username", userDetails.getUsername())
                .withClaim("accountId", accountId)
                .withClaim("authorities", userDetails.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList())
                .withExpiresAt(generateExpirationDate())
                .sign(algorithm);
    }
    public String generateHeaderToken(UserDetails userDetails, Long accountId) {
        String token = generateToken( accountId, userDetails);
        return addHeader(token);
    }
    public String addHeader(String token) {
        return "Bearer " + token;
    }
    public Boolean forbiddenJWT(DecodedJWT jwt) {
        if (jwt == null) {
            return false;
        }
        String jid = jwt.getId();
        Date expiration = jwt.getExpiresAt();
        return forbiddenJWTByRedis(jid,expiration);
    }
    private Boolean forbiddenJWTByRedis(String jid,Date expiration) {
        if (jid == null) {
            return false;
        }
        String key = Const.JWT_INVALID_HEADER + jid;
        if (stringRedisTemplate.hasKey(key)) {
            return true;
        }
        try {
            long duration = Math.max(0,expiration.getTime() - System.currentTimeMillis());
            stringRedisTemplate.opsForValue().set(key, "", duration, TimeUnit.MILLISECONDS);
            return true;
        }
        catch (Exception e) {
            return false;
        }
    }
    private Boolean isTokenForbidden(DecodedJWT jwt) {
        if (jwt == null) {
            return false;
        }
        String jid = jwt.getId();
        if (jid == null) {
            return false;
        }
        return stringRedisTemplate.hasKey(Const.JWT_INVALID_HEADER + jid);
    }
    public DecodedJWT verifyHeaderToken(String headerToken) {
        String token=convertToken(headerToken);
        return this.verifyToken(token);
    }
    public DecodedJWT verifyToken(String token) {
        if (token == null) {
            return null;
        }
        try {
            DecodedJWT jwt = jwtVerifier.verify(token);
            if(isTokenForbidden(jwt)) {
                return null;
            }
            return jwt;
        } catch (Exception e) {
            return null;
        }
    }
    public UserDetails getUserDetails(DecodedJWT jwt)  {
        if (jwt == null) {
            return null;
        }
        Map<String, Claim> claims = jwt.getClaims();
        return User.withUsername(claims.get("username").asString())
                .password("")
                .authorities(claims.get("authorities").asArray(String.class))
                .build();
    }
    public Long getAccountId(DecodedJWT jwt) {
        if (jwt == null) {
            return null;
        }
        return jwt.getClaim("accountId").asLong();
    }
}
