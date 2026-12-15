package com.tflow.template.${appNameCombination}.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@ComponentScan("com.tflow")
public class ${appNameCamel}Server {
    public static void main(String[] args) {
        SpringApplication.run(${appNameCamel}Server.class);
    }
}
