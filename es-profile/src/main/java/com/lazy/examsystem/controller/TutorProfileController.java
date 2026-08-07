package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.util.CurrentUserUtils;
import com.lazy.examsystem.pojo.dto.TutorProfileDto;
import com.lazy.examsystem.pojo.entity.TutorProfile;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.profile.TutorProfileService;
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

    @GetMapping
    public RestBean<List<TutorProfile>> list() {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        return RestBean.success(tutorProfileService.listVisible(user));
    }

    @GetMapping("/{id}")
    public RestBean<TutorProfile> get(@PathVariable Long id) {
        return RestBean.success(tutorProfileService.getById(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution')")
    public RestBean<String> create(@RequestBody TutorProfileDto dto) {
        TutorProfile profile = new TutorProfile();
        BeanUtils.copyProperties(dto, profile);
        tutorProfileService.save(profile);
        return RestBean.success();
    }

    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution')")
    @PutMapping("/{id}")
    public RestBean<String> update(@PathVariable Long id,
                                   @RequestBody TutorProfileDto dto) {
        TutorProfile existing = tutorProfileService.getById(id);
        BeanUtils.copyProperties(dto, existing);
        tutorProfileService.updateById(existing);
        return RestBean.success();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution')")
    public RestBean<String> delete(@PathVariable Long id) {
        tutorProfileService.removeById(id);
        return RestBean.success();
    }
}
