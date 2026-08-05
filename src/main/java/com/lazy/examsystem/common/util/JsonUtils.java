package com.lazy.examsystem.common.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.IOException;
import java.io.InputStream;

public class JsonUtils {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private JsonUtils() {
    }

    // ---- 序列化 ----

    /**
     * 对象 → JSON 字符串
     */
    public static String toJson(Object obj) {
        try {
            return MAPPER.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("JSON 序列化失败", e);
        }
    }

    /**
     * 对象 → 格式化 JSON（日志/调试用）
     */
    public static String toPrettyJson(Object obj) {
        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("JSON 序列化失败", e);
        }
    }

    // ---- 反序列化 ----

    /**
     * JSON 字符串 → 对象
     */
    public static <T> T fromJson(String json, Class<T> clazz) {
        try {
            return MAPPER.readValue(json, clazz);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("JSON 反序列化失败", e);
        }
    }

    /**
     * JSON 字符串 → 泛型对象（如 List、Map）
     * <pre>{@code
     * List<User> users = JsonUtils.fromJson(json, new TypeReference<>() {});
     * }</pre>
     */
    public static <T> T fromJson(String json, TypeReference<T> typeRef) {
        try {
            return MAPPER.readValue(json, typeRef);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("JSON 反序列化失败", e);
        }
    }

    /**
     * InputStream → 对象（读取文件/资源用）
     */
    public static <T> T fromStream(InputStream input, Class<T> clazz) {
        try {
            return MAPPER.readValue(input, clazz);
        } catch (IOException e) {
            throw new RuntimeException("JSON 读取失败", e);
        }
    }

    // ---- 转换 ----

    /**
     * 对象间转换（DTO → VO 等）
     */
    public static <T> T convert(Object from, Class<T> toClazz) {
        return MAPPER.convertValue(from, toClazz);
    }
}