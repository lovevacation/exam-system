package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.util.CurrentUserUtils;
import com.lazy.examsystem.pojo.entity.Institution;
import com.lazy.examsystem.service.manage.InstitutionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/institutions")
@RequiredArgsConstructor
public class InstitutionController {

    private final InstitutionService institutionService;

    @GetMapping
    public RestBean<List<Institution>> list() {
        return RestBean.success(institutionService.list());
    }

    @GetMapping("/{id}")
    public RestBean<Institution> get(@PathVariable Long id) {
        return RestBean.success(institutionService.getById(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('data:write_all')")
    public RestBean<String> create(@RequestBody Institution institution,
                                   @RequestParam String teacherNo) {
        Long accountId = CurrentUserUtils.getCurrentUser().getAccountId();
        institutionService.createWithAdmin(institution, accountId, teacherNo);
        return RestBean.success();
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('data:write_all')")
    public RestBean<String> update(@PathVariable Long id, @RequestBody Institution institution) {
        institution.setId(id);
        institutionService.updateById(institution);
        return RestBean.success();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('data:write_all')")
    public RestBean<String> delete(@PathVariable Long id) {
        institutionService.removeById(id);
        return RestBean.success();
    }
}
