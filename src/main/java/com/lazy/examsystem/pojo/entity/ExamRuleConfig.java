package com.lazy.examsystem.pojo.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 组卷规则配置（对应 ExamRule.rules_json）
 */
@Data
@NoArgsConstructor
public class ExamRuleConfig {

    private List<SectionRule> sections;

    @JsonProperty("knowledge_point_coverage")
    private KnowledgePointCoverage knowledgePointCoverage;

    /**
     * 单个题型的规则
     */
    @Data
    @NoArgsConstructor
    public static class SectionRule {
        /**
         * 题型：CHOICE / TRUE_FALSE / FILL_BLANK / SHORT_ANSWER
         */
        private String type;
        /**
         * 题目数量
         */
        private Integer count;
        /**
         * 每题分值
         */
        private Integer scorePerQ;
        /**
         * 难度分布
         */
        private Difficulty difficulty;
    }

    /**
     * 难度分布
     */
    @Data
    @NoArgsConstructor
    public static class Difficulty {
        private Integer easy;
        private Integer medium;
        private Integer hard;
    }

    /**
     * 知识点覆盖配置
     */
    @Data
    @NoArgsConstructor
    public static class KnowledgePointCoverage {
        /**
         * 每个知识点最少出题数
         */
        @JsonProperty("min_per_kp")
        private Integer minPerKp;
        /**
         * 排除近 N 次考试已出的题
         */
        @JsonProperty("exclude_recent_exam_count")
        private Integer excludeRecentExamCount;
    }
}
