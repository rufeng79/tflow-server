package com.tflow.example.internalapp.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@ComponentScan("com.tflow")
public class InternalAppServer {
    public static void main(String[] args) {
        SpringApplication.run(InternalAppServer.class);
    }
}
