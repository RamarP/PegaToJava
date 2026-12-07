package com.example.cases;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class CaseImportApplication {
    public static void main(String[] args) { SpringApplication.run(CaseImportApplication.class, args); }
}
