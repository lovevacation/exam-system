package com.lazy.launch;

import com.lazy.examsystem.question.service.QuestionService;
import com.lazy.examsystem.space.service.SpaceAccess;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** 启动独立考试和组卷服务。 */
@SpringBootApplication(
    scanBasePackages = {
      "com.lazy.examsystem.runtime",
      "com.lazy.examsystem.auth",
      "com.lazy.examsystem.identity",
      "com.lazy.examsystem.exam",
      "com.lazy.examsystem.paper"
    })
@MapperScan(
    basePackages = "com.lazy.examsystem",
    annotationClass = org.apache.ibatis.annotations.Mapper.class)
@Import({SpaceAccess.class, QuestionService.class})
public class ExamApplication {
  public static void main(String[] args) {
    var application = new SpringApplication(ExamApplication.class);
    application.setDefaultProperties(java.util.Map.of("spring.application.name", "es-exam"));
    application.run(args);
  }
}
