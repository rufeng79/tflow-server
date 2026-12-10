package com.tflow.app.sys.server.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class SecurityExtensionConfig {
    /**
     * 密码编码器（委托编码器，默认 bcrypt）。
     *
     * <p>授权服务器模块（{@code tflow-security-authorization-server}）里也有一份同名用途的
     * {@code PasswordEncoder} Bean，本模块不依赖它，所以自己注册一份；标 {@code @Primary}
     * 是为了两个模块同时在 classpath 上时注入不歧义（两边都是
     * {@code createDelegatingPasswordEncoder()}，行为一致）。
     */
    @Bean
    @Primary
    public PasswordEncoder systemPasswordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
