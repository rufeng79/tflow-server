package com.tflow.function.security.resource.customizer;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;

// 公共包
@FunctionalInterface
public interface ResourceServerSecurityCustomizer {
    void customize(HttpSecurity http);
}