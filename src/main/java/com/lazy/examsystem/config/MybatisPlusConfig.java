package com.lazy.examsystem.config;

import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 配置
 * <p>
 * 关键：将 Spring 容器的 ObjectMapper 注入 JacksonTypeHandler，
 * 确保 JSON 字段读写时使用统一的序列化配置（JavaTimeModule、日期格式等）。
 */
@Configuration
public class
MybatisPlusConfig {
    private final ObjectMapper objectMapper;

    public MybatisPlusConfig(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        PaginationInnerInterceptor paginationInnerInterceptor = new PaginationInnerInterceptor();
        paginationInnerInterceptor.setOverflow(true);
        paginationInnerInterceptor.setMaxLimit(1000L);
        interceptor.addInnerInterceptor(paginationInnerInterceptor);
        return interceptor;
    }

    @PostConstruct
    public void setUpJacksonTypeHandler() {
        JacksonTypeHandler.setObjectMapper(objectMapper);
    }
}
