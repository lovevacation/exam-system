package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.pojo.dto.CourseDto;
import com.lazy.examsystem.pojo.entity.Course;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.AccountService;
import com.lazy.examsystem.service.CourseService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/courses")
@RequiredArgsConstructor
public class CourseController {

    private final CourseService courseService;
    private final AccountService accountService;

    @GetMapping
    public RestBean<List<Course>> list() {
        return RestBean.success(courseService.list());
    }

    @GetMapping("/{id}")
    public RestBean<Course> get(@PathVariable Long id) {
        return RestBean.success(courseService.getById(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','INSTITUTION_ADMIN')")
    public RestBean<String> create(@RequestBody CourseDto dto) {
        Course course = new Course();
        BeanUtils.copyProperties(dto, course);
        courseService.save(course);
        return RestBean.success();
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','INSTITUTION_ADMIN')")
    public RestBean<String> update(@PathVariable Long id, @RequestBody CourseDto dto) {
        Course course = new Course();
        course.setId(id);
        BeanUtils.copyProperties(dto, course);
        courseService.updateById(course);
        return RestBean.success();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('SYSTEM_ADMIN','INSTITUTION_ADMIN')")
    public RestBean<String> delete(@PathVariable Long id,
                                   @RequestAttribute("accountId") Long accountId) {
        CurrentUser user = accountService.buildCurrentUser(accountId);
        courseService.deleteCourse(id, user);
        return RestBean.success();
    }
}
