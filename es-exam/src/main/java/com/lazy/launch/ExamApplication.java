package com.lazy.launch;

import com.lazy.examsystem.question.service.QuestionService;
import com.lazy.examsystem.space.SpaceAccess;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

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
    SpringApplication.run(ExamApplication.class, args);
  }
}
