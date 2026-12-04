package com.lazy.examsystem.runtime.web;

import com.lazy.examsystem.common.DomainException;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

/** 将业务拒绝和请求校验错误转换为稳定的 HTTP 响应。 */
@RestControllerAdvice
public class ApiErrors {
  @ExceptionHandler(DomainException.class)
  ResponseEntity<?> domain(DomainException e) {
    return ResponseEntity.status(e.status()).body(Map.of("message", e.getMessage()));
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<?> constraint(DataIntegrityViolationException e) {
    return ResponseEntity.status(409).body(Map.of("message", "关系约束冲突或对象已存在"));
  }

  @ExceptionHandler({MethodArgumentNotValidException.class,
      org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
  ResponseEntity<?> invalid() {
    return ResponseEntity.badRequest().body(Map.of("message", "请求字段不合法"));
  }

  @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
  ResponseEntity<?> malformedJson(
      org.springframework.http.converter.HttpMessageNotReadableException e) {
    // Do not log parser exceptions: their values can contain a submitted answer.
    return ResponseEntity.badRequest().body(Map.of("message", "JSON字段、类型或结构不合法"));
  }

  @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
  ResponseEntity<?> uploadTooLarge(
      org.springframework.web.multipart.MaxUploadSizeExceededException e) {
    return ResponseEntity.status(413).body(Map.of("message", "附件超过上传大小限制"));
  }
}
