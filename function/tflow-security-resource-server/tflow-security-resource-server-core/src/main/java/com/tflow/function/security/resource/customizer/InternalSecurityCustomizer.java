package com.tflow.function.security.resource.customizer;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;

// 公共包
@FunctionalInterface
public interface InternalSecurityCustomizer {
    void customize(HttpSecurity http);
}