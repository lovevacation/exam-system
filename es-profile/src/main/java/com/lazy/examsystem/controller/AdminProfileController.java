package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.pojo.entity.AdminProfile;
import com.lazy.examsystem.service.profile.AdminProfileService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin-profiles")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('data:write_all')")
public class AdminProfileController {

    private final AdminProfileService adminProfileService;

    @GetMapping
    public RestBean<List<AdminProfile>> list() {
        return RestBean.success(adminProfileService.list());
    }

    @GetMapping("/{id}")
    public RestBean<AdminProfile> get(@PathVariable Long id) {
        return RestBean.success(adminProfileService.getById(id));
    }

    @PostMapping
    public RestBean<String> create(@RequestBody AdminProfile admin) {
        adminProfileService.save(admin);
        return RestBean.success();
    }

    @PutMapping("/{id}")
    public RestBean<String> update(@PathVariable Long id, @RequestBody AdminProfile admin) {
        admin.setId(id);
        adminProfileService.updateById(admin);
        return RestBean.success();
    }

    @DeleteMapping("/{id}")
    public RestBean<String> delete(@PathVariable Long id) {
        adminProfileService.removeById(id);
        return RestBean.success();
    }
}
