package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.mapper.ProfileMapper;
import com.lazy.examsystem.mapper.ProfileRoleRelMapper;
import com.lazy.examsystem.pojo.entity.Profile;
import com.lazy.examsystem.pojo.runTime.ProfileStatus;
import com.lazy.examsystem.service.ProfileService;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

import java.util.List;

@Setter
@RequiredArgsConstructor
public class ProfileServiceImpl extends ServiceImpl<ProfileMapper, com.lazy.examsystem.pojo.entity.Profile> implements ProfileService {
    private final ProfileRoleRelMapper profileRoleRelMapper;
    private final ProfileMapper profileMapper;
    public ProfileStatus buildProfileStatus(Long accountId,Long profileId)
    {
        Profile profile = profileMapper.selectById(profileId);
        if(profile == null)
        {
            return null;
        }
        List<String> permissions = profileRoleRelMapper.selectPermissions(profileId);
        return ProfileStatus.builder()
                .role(profile.getRole())
                .permissions(permissions)
                .build();
    }
}
