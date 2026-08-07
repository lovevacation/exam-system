package com.lazy.examsystem.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.lazy.examsystem.common.exception.AccountBannedException;
import com.lazy.examsystem.common.exception.IllegalArgsException;
import com.lazy.examsystem.common.util.JWTUtils;
import com.lazy.examsystem.mapper.LearnerProfileMapper;
import com.lazy.examsystem.mapper.ProfileRoleRelMapper;
import com.lazy.examsystem.mapper.RoleMapper;
import com.lazy.examsystem.mapper.TutorProfileMapper;
import com.lazy.examsystem.pojo.entity.Account;
import com.lazy.examsystem.pojo.entity.LearnerProfile;
import com.lazy.examsystem.pojo.entity.ProfileRoleRel;
import com.lazy.examsystem.pojo.entity.Role;
import com.lazy.examsystem.pojo.entity.TutorProfile;
import com.lazy.examsystem.service.auth.AccountService;
import com.lazy.examsystem.service.auth.AuthService;
import lombok.RequiredArgsConstructor;
import org.apache.ibatis.annotations.Param;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {
    private final AccountService accountService;
    private final AuthenticationManager authenticationManager;
    private final JWTUtils jwtUtils;
    private final ProfileRoleRelMapper profileRoleRelMapper;
    private final TutorProfileMapper tutorProfileMapper;
    private final LearnerProfileMapper learnerProfileMapper;
    private final RoleMapper roleMapper;

    @Override
    public String login(@Param("username") String username, @Param("password") String password) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(username, password));
        UserDetails userDetails = (UserDetails) authentication.getPrincipal();
        Account account = accountService.lambdaQuery()
                .eq(Account::getUsername, userDetails.getUsername()).one();
        if (account == null) {
            throw new UsernameNotFoundException("账号或密码错误");
        }
        if (Boolean.FALSE.equals(account.getEnabled())) {
            throw new AccountBannedException("账号已被封禁");
        }
        Long profileId = lookupProfileId(account);
        Long institutionId = account.getInstitutionId();
        List<Long> roleIds = loadRoleIds(account);
        // 缓存每个 role 的权限到 Redis
        for (Long roleId : roleIds) {
            List<String> perms = profileRoleRelMapper.selectPermissionsForRole(roleId);
            if (perms != null && !perms.isEmpty()) {
                jwtUtils.cacheRolePermissions(roleId, perms);
            }
        }
        String token = jwtUtils.generateToken(account.getId(), account.getUsername(),
                account.getJwtVersion(), profileId, institutionId, roleIds);
        jwtUtils.recordVersion(account.getId(), account.getJwtVersion());
        return token;
    }

    @Override
    public void logout(Long accountId) {
        jwtUtils.increaseJWT(accountId);
    }

    @Override
    public void bindLearnerProfile(Long accountId, Long institutionId, String studentNo) {
        LearnerProfile p = learnerProfileMapper.selectOne(
                new LambdaQueryWrapper<LearnerProfile>()
                        .eq(LearnerProfile::getInstitutionId, institutionId)
                        .eq(LearnerProfile::getStudentNo, studentNo));
        if (p == null) throw new IllegalArgsException("学号不存在");
        if (p.getAccountId() != null) throw new IllegalArgsException("该身份已被绑定");
        p.setAccountId(accountId);
        learnerProfileMapper.updateById(p);
        bindDefaultRole(p.getId(), "STUDENT", "LEARNER");
    }

    @Override
    public void bindTutorProfile(Long accountId, Long institutionId, String teacherNo) {
        TutorProfile p = tutorProfileMapper.selectOne(
                new LambdaQueryWrapper<TutorProfile>()
                        .eq(TutorProfile::getInstitutionId, institutionId)
                        .eq(TutorProfile::getTeacherNo, teacherNo));
        if (p == null) throw new IllegalArgsException("工号不存在");
        if (p.getAccountId() != null) throw new IllegalArgsException("该身份已被绑定");
        p.setAccountId(accountId);
        tutorProfileMapper.updateById(p);
        bindDefaultRole(p.getId(), "TEACHER", "TUTOR");
    }

    /** 绑定基础身份角色（TUTOR / LEARNER），确保新用户登录就有权限 */
    private void bindDefaultRole(Long profileId, String profileType, String roleName) {
        Role role = roleMapper.selectOne(
                new LambdaQueryWrapper<Role>().eq(Role::getName, roleName));
        if (role == null) return;
        ProfileRoleRel rel = new ProfileRoleRel();
        rel.setProfileId(profileId);
        rel.setProfileType(profileType);
        rel.setRoleId(role.getId());
        profileRoleRelMapper.insert(rel);
    }

    private Long lookupProfileId(Account account) {
        return switch (account.getRole()) {
            case TUTOR -> {
                TutorProfile p = tutorProfileMapper.selectOne(
                        new LambdaQueryWrapper<TutorProfile>()
                                .eq(TutorProfile::getAccountId, account.getId()));
                yield p != null ? p.getId() : null;
            }
            case LEARNER -> {
                LearnerProfile p = learnerProfileMapper.selectOne(
                        new LambdaQueryWrapper<LearnerProfile>()
                                .eq(LearnerProfile::getAccountId, account.getId()));
                yield p != null ? p.getId() : null;
            }
        };
    }

    private List<Long> loadRoleIds(Account account) {
        return switch (account.getRole()) {
            case TUTOR -> {
                TutorProfile p = tutorProfileMapper.selectOne(
                        new LambdaQueryWrapper<TutorProfile>()
                                .eq(TutorProfile::getAccountId, account.getId()));
                yield p != null ? profileRoleRelMapper.selectRoleIds(p.getId(), "TEACHER") : List.of();
            }
            case LEARNER -> {
                LearnerProfile p = learnerProfileMapper.selectOne(
                        new LambdaQueryWrapper<LearnerProfile>()
                                .eq(LearnerProfile::getAccountId, account.getId()));
                yield p != null ? profileRoleRelMapper.selectRoleIds(p.getId(), "STUDENT") : List.of();
            }
        };
    }
}
