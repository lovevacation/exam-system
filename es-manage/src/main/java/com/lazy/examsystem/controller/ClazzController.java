package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.util.CurrentUserUtils;
import com.lazy.examsystem.pojo.dto.ClazzDto;
import com.lazy.examsystem.pojo.entity.Clazz;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.manage.ClazzService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/clazzes")
@RequiredArgsConstructor
public class ClazzController {

    private final ClazzService clazzService;

    @GetMapping
    public RestBean<List<Clazz>> list() {
        return RestBean.success(clazzService.list());
    }

    @GetMapping("/{id}")
    public RestBean<Clazz> get(@PathVariable Long id) {
        return RestBean.success(clazzService.getById(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution')")
    public RestBean<String> create(@RequestBody ClazzDto dto) {
        Clazz clazz = new Clazz();
        BeanUtils.copyProperties(dto, clazz);
        clazzService.save(clazz);
        return RestBean.success();
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution')")
    public RestBean<String> update(@PathVariable Long id, @RequestBody ClazzDto dto) {
        Clazz clazz = new Clazz();
        clazz.setId(id);
        BeanUtils.copyProperties(dto, clazz);
        clazzService.updateById(clazz);
        return RestBean.success();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('data:write_all','data:write_institution')")
    public RestBean<String> delete(@PathVariable Long id) {
        CurrentUser user = CurrentUserUtils.getCurrentUser();
        clazzService.deleteClazz(id, user);
        return RestBean.success();
    }
}
