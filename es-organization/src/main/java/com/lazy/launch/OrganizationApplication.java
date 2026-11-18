package com.lazy.launch;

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
      "com.lazy.examsystem.organization"
    })
@MapperScan(
    basePackages = "com.lazy.examsystem",
    annotationClass = org.apache.ibatis.annotations.Mapper.class)
@Import({SpaceAccess.class})
public class OrganizationApplication {
  public static void main(String[] args) {
    SpringApplication.run(OrganizationApplication.class, args);
  }
}
