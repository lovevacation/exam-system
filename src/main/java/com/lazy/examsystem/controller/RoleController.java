package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.pojo.entity.Role;
import com.lazy.examsystem.service.RoleService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/roles")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('data:write_all')")
public class RoleController {

    private final RoleService roleService;

    @GetMapping
    public RestBean<List<Role>> list() { return RestBean.success(roleService.list()); }

    @GetMapping("/{id}")
    public RestBean<Role> get(@PathVariable Long id) { return RestBean.success(roleService.getById(id)); }

    @PostMapping
    public RestBean<String> create(@RequestBody Role role) { roleService.save(role); return RestBean.success(); }

    @PutMapping("/{id}")
    public RestBean<String> update(@PathVariable Long id, @RequestBody Role role) {
        role.setId(id); roleService.updateById(role); return RestBean.success();
    }

    @DeleteMapping("/{id}")
    public RestBean<String> delete(@PathVariable Long id) { roleService.removeById(id); return RestBean.success(); }
}
