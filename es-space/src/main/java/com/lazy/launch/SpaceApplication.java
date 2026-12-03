package com.lazy.launch;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** 启动独立空间服务。 */
@SpringBootApplication(
    scanBasePackages = {
      "com.lazy.examsystem.runtime",
      "com.lazy.examsystem.auth",
      "com.lazy.examsystem.identity",
      "com.lazy.examsystem.space"
    })
@MapperScan(
    basePackages = "com.lazy.examsystem",
    annotationClass = org.apache.ibatis.annotations.Mapper.class)
public class SpaceApplication {
  public static void main(String[] args) {
    var application = new SpringApplication(SpaceApplication.class);
    application.setDefaultProperties(java.util.Map.of("spring.application.name", "es-space"));
    application.run(args);
  }
}
