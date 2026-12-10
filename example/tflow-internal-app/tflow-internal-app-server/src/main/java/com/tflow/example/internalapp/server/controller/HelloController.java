package com.tflow.example.internalapp.server.controller;

import com.tflow.function.common.struct.Result;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/internal-app-server")
public class HelloController {

    @GetMapping("/hello")
    @PreAuthorize("hasAuthority('internal-app:api:hello')")
    public Result<String> hello() {
        return Result.ok("Hello, World!");
    }
}
