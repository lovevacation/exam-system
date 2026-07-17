package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.exception.PermissionDeniedException;
import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.pojo.dto.TutorProfileDto;
import com.lazy.examsystem.pojo.entity.TutorProfile;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.AccountService;
import com.lazy.examsystem.service.TutorProfileService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/tutors")
@RequiredArgsConstructor
public class TutorProfileController {

    private final TutorProfileService tutorProfileService;
    private final AccountService accountService;

    @GetMapping
    public RestBean<List<TutorProfile>> list() {
        return RestBean.success(tutorProfileService.list());
    }

    @GetMapping("/{id}")
    public RestBean<TutorProfile> get(@PathVariable Long id) {
        return RestBean.success(tutorProfileService.getById(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','INSTITUTION_ADMIN')")
    public RestBean<String> create(@RequestBody TutorProfileDto dto) {
        TutorProfile profile = new TutorProfile();
        BeanUtils.copyProperties(dto, profile);
        tutorProfileService.save(profile);
        return RestBean.success();
    }

    @PutMapping("/{id}")
    public RestBean<String> update(@PathVariable Long id,
                                   @RequestBody TutorProfileDto dto,
                                   @RequestAttribute("accountId") Long accountId) {
        TutorProfile existing = tutorProfileService.getById(id);
        CurrentUser user = accountService.buildCurrentUser(accountId);
        boolean isOwner = existing.getAccountId() != null
                && existing.getAccountId().equals(accountId);
        boolean isAdmin = user.getRole().name().equals("SYSTEM_ADMIN")
                || user.getRole().name().equals("INSTITUTION_ADMIN");
        if (!isOwner && !isAdmin) {
            throw new PermissionDeniedException("无权修改他人资料");
        }
        BeanUtils.copyProperties(dto, existing);
        tutorProfileService.updateById(existing);
        return RestBean.success();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','INSTITUTION_ADMIN')")
    public RestBean<String> delete(@PathVariable Long id) {
        tutorProfileService.removeById(id);
        return RestBean.success();
    }
}
