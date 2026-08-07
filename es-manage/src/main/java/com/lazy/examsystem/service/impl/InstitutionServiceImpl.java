package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.lazy.examsystem.mapper.InstitutionMapper;
import com.lazy.examsystem.mapper.ProfileRoleRelMapper;
import com.lazy.examsystem.mapper.RoleMapper;
import com.lazy.examsystem.mapper.TutorProfileMapper;
import com.lazy.examsystem.pojo.entity.Institution;
import com.lazy.examsystem.pojo.entity.ProfileRoleRel;
import com.lazy.examsystem.pojo.entity.Role;
import com.lazy.examsystem.pojo.entity.TutorProfile;
import com.lazy.examsystem.service.manage.InstitutionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InstitutionServiceImpl extends ServiceImpl<InstitutionMapper, Institution>
        implements InstitutionService {

    private final ProfileRoleRelMapper profileRoleRelMapper;
    private final RoleMapper roleMapper;
    private final TutorProfileMapper tutorProfileMapper;

    @Override
    @Transactional
    public void createWithAdmin(Institution institution, Long accountId, String teacherNo) {
        this.save(institution);
        TutorProfile profile = new TutorProfile();
        profile.setAccountId(accountId);
        profile.setInstitutionId(institution.getId());
        profile.setTeacherNo(teacherNo);
        profile.setName("机构管理员");
        tutorProfileMapper.insert(profile);

        Role adminRole = roleMapper.selectOne(
                new LambdaQueryWrapper<Role>().eq(Role::getName, "INSTITUTION_ADMIN"));
        if (adminRole == null) return;
        ProfileRoleRel rel = new ProfileRoleRel();
        rel.setProfileId(profile.getId());
        rel.setProfileType("TEACHER");
        rel.setRoleId(adminRole.getId());
        profileRoleRelMapper.insert(rel);
    }
}
