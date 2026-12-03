package com.lazy.launch;

import com.lazy.examsystem.space.service.SpaceAccess;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** 启动独立题库服务。 */
@SpringBootApplication(
    scanBasePackages = {
      "com.lazy.examsystem.runtime",
      "com.lazy.examsystem.auth",
      "com.lazy.examsystem.identity",
      "com.lazy.examsystem.question"
    })
@MapperScan(
    basePackages = "com.lazy.examsystem",
    annotationClass = org.apache.ibatis.annotations.Mapper.class)
@Import({SpaceAccess.class})
public class QuestionApplication {
  public static void main(String[] args) {
    var application = new SpringApplication(QuestionApplication.class);
    application.setDefaultProperties(java.util.Map.of("spring.application.name", "es-questionbase"));
    application.run(args);
  }
}
