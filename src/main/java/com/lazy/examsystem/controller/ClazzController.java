package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.pojo.dto.ClazzDto;
import com.lazy.examsystem.pojo.entity.Clazz;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.AccountService;
import com.lazy.examsystem.service.ClazzService;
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
    private final AccountService accountService;

    @GetMapping
    public RestBean<List<Clazz>> list() {
        return RestBean.success(clazzService.list());
    }

    @GetMapping("/{id}")
    public RestBean<Clazz> get(@PathVariable Long id) {
        return RestBean.success(clazzService.getById(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','INSTITUTION_ADMIN')")
    public RestBean<String> create(@RequestBody ClazzDto dto) {
        Clazz clazz = new Clazz();
        BeanUtils.copyProperties(dto, clazz);
        clazzService.save(clazz);
        return RestBean.success();
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','INSTITUTION_ADMIN')")
    public RestBean<String> update(@PathVariable Long id, @RequestBody ClazzDto dto) {
        Clazz clazz = new Clazz();
        clazz.setId(id);
        BeanUtils.copyProperties(dto, clazz);
        clazzService.updateById(clazz);
        return RestBean.success();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','INSTITUTION_ADMIN')")
    public RestBean<String> delete(@PathVariable Long id,
                                   @RequestAttribute("accountId") Long accountId) {
        CurrentUser user = accountService.buildCurrentUser(accountId);
        clazzService.deleteClazz(id, user);
        return RestBean.success();
    }
}
