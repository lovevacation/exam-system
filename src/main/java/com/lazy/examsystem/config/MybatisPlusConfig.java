package com.lazy.examsystem.config;

import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 配置
 * <p>
 * 关键：将 Spring 容器的 ObjectMapper 注入 JacksonTypeHandler，
 * 确保 JSON 字段读写时使用统一的序列化配置（JavaTimeModule、日期格式等）。
 */
@Configuration
public class MybatisPlusConfig {

    private final ObjectMapper objectMapper;

    public MybatisPlusConfig(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    public void setUpJacksonTypeHandler() {
        JacksonTypeHandler.setObjectMapper(objectMapper);
    }
}
