package com.tflow.gateway;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class GatewayServer {

  @Value("${spring.cloud.gateway.server.webflux.routes[0].id}")
  String predicate;

  public static void main(String[] args) {
    SpringApplication.run(GatewayServer.class, args);
  }

}