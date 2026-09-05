package com.lazy.examsystem.redisMapper;

import com.lazy.examsystem.common.constparams.Const;
import com.lazy.examsystem.pojo.runTime.ProfileStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
public class AuthRedisMapper {
    @Value("${auth.expiration-hours}")
    private final int expirationHours;
    private final RedisTemplate<String, Object> redisTemplate;
    public ProfileStatus getProfileStatus(Long accountId,Long profileId)
    {
        return (ProfileStatus) redisTemplate.opsForValue().get(Const.PERMISSIONS_KEY_PREFIX + accountId + ":" + profileId);
    }
    public void saveProfileStatus(Long accountId, Long profileId, ProfileStatus profileStatus) {
        redisTemplate.opsForValue().set(Const.PERMISSIONS_KEY_PREFIX + accountId + ":" + profileId, profileStatus, expirationHours, TimeUnit.HOURS);
    }
    public void deleteProfileStatus(Long accountId, Long profileId) {
        redisTemplate.delete(Const.PERMISSIONS_KEY_PREFIX + accountId + ":" + profileId);
    }
    public boolean hasProfileStatusKey(Long accountId, Long profileId) {
        return redisTemplate.hasKey(Const.PERMISSIONS_KEY_PREFIX + accountId + ":" + profileId);
    }
}