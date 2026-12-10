package com.tflow.app.auth.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@ComponentScan("com.tflow")
public class AuthServer {
    public static void main(String[] args) {
        SpringApplication.run(AuthServer.class);
    }
}
