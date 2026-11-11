package com.lazy.examsystem.service.impl;

import com.lazy.examsystem.pojo.runTime.ProfileStatus;
import com.lazy.examsystem.redisMapper.AuthRedisMapper;
import com.lazy.examsystem.service.AuthService;
import com.lazy.examsystem.service.ProfileService;
import com.lazy.examsystem.utils.JWTUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {
    private final JWTUtils jwtUtils;
    private final AuthRedisMapper authRedisMapper;
    private final ProfileService profileService;
    @Override
    public String switchProfile(Long accountId, Long jwtVersion, Long profileId, Long institutionId) {
        if(!authRedisMapper.hasProfileStatusKey(accountId, profileId)) {
            ProfileStatus profileStatus= profileService.buildProfileStatus(accountId, profileId);
            authRedisMapper.saveProfileStatus(accountId, profileId, profileStatus);
        }
        return jwtUtils.switchToken(accountId, jwtVersion, profileId,institutionId);
    }
    @Override
    public void logout(Long accountId) {

    }
    @Override
    public String login(String username,String password)
    {
        jwtUtils.generateToken();
    }
    @Override
    public void bindLearnerProfile(Long accountId, Long institutionId, String studentNo) {

    }

    @Override
    public void bindTutorProfile(Long accountId, Long institutionId, String teacherNo) {

    }

}
