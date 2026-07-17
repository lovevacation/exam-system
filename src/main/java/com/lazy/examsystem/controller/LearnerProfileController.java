package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.exception.PermissionDeniedException;
import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.pojo.dto.LearnerProfileDto;
import com.lazy.examsystem.pojo.entity.LearnerProfile;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.AccountService;
import com.lazy.examsystem.service.LearnerProfileService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/learners")
@RequiredArgsConstructor
public class LearnerProfileController {

    private final LearnerProfileService learnerProfileService;
    private final AccountService accountService;

    @GetMapping
    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','INSTITUTION_ADMIN')")
    public RestBean<List<LearnerProfile>> list() {
        return RestBean.success(learnerProfileService.list());
    }

    @GetMapping("/{id}")
    public RestBean<LearnerProfile> get(@PathVariable Long id) {
        return RestBean.success(learnerProfileService.getById(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','INSTITUTION_ADMIN')")
    public RestBean<String> create(@RequestBody LearnerProfileDto dto) {
        LearnerProfile profile = new LearnerProfile();
        BeanUtils.copyProperties(dto, profile);
        learnerProfileService.save(profile);
        return RestBean.success();
    }

    @PutMapping("/{id}")
    public RestBean<String> update(@PathVariable Long id,
                                   @RequestBody LearnerProfileDto dto,
                                   @RequestAttribute("accountId") Long accountId) {
        LearnerProfile existing = learnerProfileService.getById(id);
        CurrentUser user = accountService.buildCurrentUser(accountId);
        // 本人 OR 管理员
        boolean isOwner = existing.getAccountId() != null
                && existing.getAccountId().equals(accountId);
        boolean isAdmin = user.getRole().name().equals("SYSTEM_ADMIN")
                || user.getRole().name().equals("INSTITUTION_ADMIN");
        if (!isOwner && !isAdmin) {
            throw new PermissionDeniedException("无权修改他人资料");
        }
        BeanUtils.copyProperties(dto, existing);
        learnerProfileService.updateById(existing);
        return RestBean.success();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','INSTITUTION_ADMIN')")
    public RestBean<String> delete(@PathVariable Long id) {
        learnerProfileService.removeById(id);
        return RestBean.success();
    }
}
