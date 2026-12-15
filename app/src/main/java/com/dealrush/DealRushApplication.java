package com.dealrush;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
public class DealRushApplication {

    public static void main(String[] args) {
        SpringApplication.run(DealRushApplication.class, args);
    }
}
