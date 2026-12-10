package com.tflow.app.bpm.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@ComponentScan("com.tflow")
public class BpmServer {
    public static void main(String[] args) {
        SpringApplication.run(BpmServer.class);
    }
}
