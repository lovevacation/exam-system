package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.pojo.entity.KnowledgePoint;
import com.lazy.examsystem.service.questionbase.KnowledgePointService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/knowledge-points")
@RequiredArgsConstructor
public class KnowledgePointController {

    private final KnowledgePointService knowledgePointService;

    @GetMapping
    public RestBean<List<KnowledgePoint>> list() {
        return RestBean.success(knowledgePointService.list());
    }

    @GetMapping("/{id}")
    public RestBean<KnowledgePoint> get(@PathVariable Long id) {
        return RestBean.success(knowledgePointService.getById(id));
    }

    @PostMapping
    public RestBean<KnowledgePoint> create(@RequestBody KnowledgePoint kp) {
        knowledgePointService.save(kp);
        return RestBean.success(kp);
    }

    @PutMapping("/{id}")
    public RestBean<String> update(@PathVariable Long id, @RequestBody KnowledgePoint kp) {
        kp.setId(id);
        knowledgePointService.updateById(kp);
        return RestBean.success();
    }

    @DeleteMapping("/{id}")
    public RestBean<String> delete(@PathVariable Long id) {
        knowledgePointService.removeById(id);
        return RestBean.success();
    }
}
