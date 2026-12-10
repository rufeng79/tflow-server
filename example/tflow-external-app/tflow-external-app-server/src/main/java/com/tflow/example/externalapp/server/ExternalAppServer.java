package com.tflow.example.externalapp.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@ComponentScan("com.tflow")
public class ExternalAppServer {
    public static void main(String[] args) {
        SpringApplication.run(ExternalAppServer.class);
    }
}
