package com.gtk;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Điểm khởi động duy nhất. Module gtk-start phụ thuộc gtk-controller -> application -> domain/infrastructure,
 * nên component scan "com.gtk" quét được bean của tất cả các tầng.
 */
@SpringBootApplication
@EnableScheduling
public class StartApplication {
    public static void main(String[] args) {
        SpringApplication.run(StartApplication.class, args);
    }
}
