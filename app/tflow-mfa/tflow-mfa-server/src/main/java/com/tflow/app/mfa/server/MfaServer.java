package com.tflow.app.mfa.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@ComponentScan("com.tflow")
public class MfaServer {
    public static void main(String[] args) {
        SpringApplication.run(MfaServer.class);
    }
}
