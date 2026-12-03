package com.lazy.launch;

import com.lazy.examsystem.space.service.SpaceAccess;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** 启动独立机构与平台管理服务。 */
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
    var application = new SpringApplication(OrganizationApplication.class);
    application.setDefaultProperties(java.util.Map.of("spring.application.name", "es-organization"));
    application.run(args);
  }
}
