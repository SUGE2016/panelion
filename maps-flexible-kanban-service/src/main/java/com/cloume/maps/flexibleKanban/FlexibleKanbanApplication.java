package com.cloume.maps.flexibleKanban;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
public class FlexibleKanbanApplication {

    public static void main(String[] args) {
        SpringApplication.run(FlexibleKanbanApplication.class, args);
    }

}
