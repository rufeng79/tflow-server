package com.tflow.app.sys.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@ComponentScan("com.tflow")
public class SysServer {
    public static void main(String[] args) {
        SpringApplication.run(SysServer.class);
    }
}
