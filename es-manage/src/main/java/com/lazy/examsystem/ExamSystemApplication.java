package com.lazy.examsystem;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan(
    basePackages = "com.lazy.examsystem",
    annotationClass = org.apache.ibatis.annotations.Mapper.class)
public class ExamSystemApplication {
  public static void main(String[] args) {
    SpringApplication.run(ExamSystemApplication.class, args);
  }
}
