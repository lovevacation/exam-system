package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.util.JWTUtils;
import com.lazy.examsystem.mapper.ProfileRoleRelMapper;
import com.lazy.examsystem.mapper.RolePermissionRelMapper;
import com.lazy.examsystem.pojo.entity.RolePermissionRel;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/role-permissions")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('data:write_all')")
public class RolePermissionController {

    private final RolePermissionRelMapper rolePermissionRelMapper;
    private final JWTUtils jwtUtils;
    private final ProfileRoleRelMapper profileRoleRelMapper;

    private void refreshRole(Long roleId) {
        java.util.List<String> perms = profileRoleRelMapper.selectPermissionsForRole(roleId);
        jwtUtils.cacheRolePermissions(roleId, perms);
    }

    @PostMapping
    public RestBean<String> assign(@RequestParam Long roleId, @RequestParam Long permissionId) {
        RolePermissionRel rel = new RolePermissionRel();
        rel.setRoleId(roleId);
        rel.setPermissionId(permissionId);
        rolePermissionRelMapper.insert(rel);
        refreshRole(roleId);
        return RestBean.success();
    }

    @DeleteMapping
    public RestBean<String> remove(@RequestParam Long roleId, @RequestParam Long permissionId) {
        rolePermissionRelMapper.delete(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<RolePermissionRel>()
                .eq(RolePermissionRel::getRoleId, roleId)
                .eq(RolePermissionRel::getPermissionId, permissionId));
        refreshRole(roleId);
        return RestBean.success();
    }
}
