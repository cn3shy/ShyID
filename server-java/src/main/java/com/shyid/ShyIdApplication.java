package com.shyid;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ShyIdApplication {

    public static void main(String[] args) {
        SpringApplication.run(ShyIdApplication.class, args);
    }
}
