package com.lazy.examsystem;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@ComponentScan(basePackages = "com.lazy.examsystem.common")
public class AuthApplication {
    public static void main(String[] args) {
        org.springframework.boot.SpringApplication.run(AuthApplication.class, args);

    }
}
