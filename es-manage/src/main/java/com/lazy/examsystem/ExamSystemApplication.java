package com.lazy.examsystem;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** 加载所有业务模块供聚合运行和集成测试。 */
@SpringBootApplication
@MapperScan(
    basePackages = "com.lazy.examsystem",
    annotationClass = org.apache.ibatis.annotations.Mapper.class)
public class ExamSystemApplication {
  public static void main(String[] args) {
    var application = new SpringApplication(ExamSystemApplication.class);
    application.setDefaultProperties(java.util.Map.of("spring.application.name", "es-manage"));
    application.run(args);
  }
}
