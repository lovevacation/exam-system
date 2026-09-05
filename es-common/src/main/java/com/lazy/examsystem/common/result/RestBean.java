package com.lazy.examsystem.common.result;

public record RestBean<T>(int code, String message, T data) {


    public static <T> RestBean<T> success(T data) {
        return new RestBean<>(200, "success", data);
    }

    public static <T> RestBean<T> success() {
        return new RestBean<>(200, "success", null);
    }

    public static <T> RestBean<Integer> error(int code, String message, Integer data) {
        return new RestBean<>(code, message, data);
    }

    public static <T> RestBean<Integer> error(String message, Integer data) {
        return new RestBean<>(500, message, data);
    }
}
