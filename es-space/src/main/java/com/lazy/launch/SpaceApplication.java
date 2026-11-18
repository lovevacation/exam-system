package com.lazy.launch;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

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
    SpringApplication.run(SpaceApplication.class, args);
  }
}
