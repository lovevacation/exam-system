package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.util.CurrentUserUtils;
import com.lazy.examsystem.pojo.dto.LearnerProfileDto;
import com.lazy.examsystem.pojo.entity.LearnerProfile;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.profile.LearnerProfileService;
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

    @GetMapping
    public RestBean<List<LearnerProfile>> list() {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        return RestBean.success(learnerProfileService.listVisible(user));
    }

    @GetMapping("/{id}")
    public RestBean<LearnerProfile> get(@PathVariable Long id) {
        return RestBean.success(learnerProfileService.getById(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution')")
    public RestBean<String> create(@RequestBody LearnerProfileDto dto) {
        LearnerProfile profile = new LearnerProfile();
        BeanUtils.copyProperties(dto, profile);
        learnerProfileService.save(profile);
        return RestBean.success();
    }

    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution')")
    @PutMapping("/{id}")
    public RestBean<String> update(@PathVariable Long id,
                                   @RequestBody LearnerProfileDto dto) {
        LearnerProfile existing = learnerProfileService.getById(id);
        BeanUtils.copyProperties(dto, existing);
        learnerProfileService.updateById(existing);
        return RestBean.success();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution')")
    public RestBean<String> delete(@PathVariable Long id) {
        learnerProfileService.removeById(id);
        return RestBean.success();
    }
}
