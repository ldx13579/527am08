package com.example.paperkg;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class PaperKnowledgeGraphApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaperKnowledgeGraphApplication.class, args);
    }
}
