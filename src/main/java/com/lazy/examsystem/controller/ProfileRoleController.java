package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.util.JWTUtils;
import com.lazy.examsystem.mapper.LearnerProfileMapper;
import com.lazy.examsystem.mapper.ProfileRoleRelMapper;
import com.lazy.examsystem.mapper.TutorProfileMapper;
import com.lazy.examsystem.pojo.entity.LearnerProfile;
import com.lazy.examsystem.pojo.entity.ProfileRoleRel;
import com.lazy.examsystem.pojo.entity.TutorProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/profile-roles")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('data:write_all')")
public class ProfileRoleController {

    private final ProfileRoleRelMapper profileRoleRelMapper;
    private final TutorProfileMapper tutorProfileMapper;
    private final LearnerProfileMapper learnerProfileMapper;
    private final JWTUtils jwtUtils;

    /** 改完角色 → 该 profile 持有者踢下线，强制重登拿新 roleIds */
    private void kickProfileOwner(Long profileId, String profileType) {
        Long accountId = null;
        if ("TEACHER".equals(profileType)) {
            TutorProfile p = tutorProfileMapper.selectById(profileId);
            accountId = p != null ? p.getAccountId() : null;
        } else if ("STUDENT".equals(profileType)) {
            LearnerProfile p = learnerProfileMapper.selectById(profileId);
            accountId = p != null ? p.getAccountId() : null;
        }
        if (accountId != null) {
            jwtUtils.increaseJWT(accountId);
        }
    }

    @PostMapping
    public RestBean<String> assign(@RequestParam Long profileId,
                                   @RequestParam String profileType,
                                   @RequestParam Long roleId) {
        ProfileRoleRel rel = new ProfileRoleRel();
        rel.setProfileId(profileId);
        rel.setProfileType(profileType);
        rel.setRoleId(roleId);
        profileRoleRelMapper.insert(rel);
        kickProfileOwner(profileId, profileType);
        return RestBean.success();
    }

    @DeleteMapping
    public RestBean<String> remove(@RequestParam Long profileId,
                                   @RequestParam String profileType,
                                   @RequestParam Long roleId) {
        profileRoleRelMapper.delete(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ProfileRoleRel>()
                .eq(ProfileRoleRel::getProfileId, profileId)
                .eq(ProfileRoleRel::getProfileType, profileType)
                .eq(ProfileRoleRel::getRoleId, roleId));
        kickProfileOwner(profileId, profileType);
        return RestBean.success();
    }
}
