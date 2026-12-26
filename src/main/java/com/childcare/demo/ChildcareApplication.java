package com.childcare.demo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class ChildcareApplication {
    public static void main(String[] args) {
        SpringApplication.run(ChildcareApplication.class, args);
    }
}
