package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.pojo.entity.Permission;
import com.lazy.examsystem.service.auth.PermissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/permissions")
@RequiredArgsConstructor
public class PermissionController {

    private final PermissionService permissionService;

    @GetMapping
    public RestBean<List<Permission>> list() { return RestBean.success(permissionService.list()); }

    @GetMapping("/{id}")
    public RestBean<Permission> get(@PathVariable Long id) { return RestBean.success(permissionService.getById(id)); }
}
