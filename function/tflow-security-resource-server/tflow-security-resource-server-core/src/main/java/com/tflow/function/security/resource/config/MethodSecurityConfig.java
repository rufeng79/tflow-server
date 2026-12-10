package com.tflow.function.security.resource.config;

import com.tflow.function.security.resource.authorize.factory.ApiAuthorizationManagerFactory;
import com.tflow.function.security.resource.client.ResourceServerClients;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.expression.method.DefaultMethodSecurityExpressionHandler;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagerFactory;
import org.springframework.security.authorization.method.PreAuthorizeAuthorizationManager;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

@EnableMethodSecurity
@Configuration
public class MethodSecurityConfig {

    /**
     * 当前资源服务器的应用名 —— 同时就是本进程的 OAuth client_id 字符串。
     * 鉴权时按它把 {@code hasAuthority(...)} 表达式里的 code 限定到本 client 范围
     * （新表 {@code permission} 的唯一键是 {@code (client_id, perm_code)}）。
     */
    @Value("${spring.application.name}")
    private String appName;
    @Autowired
    AuthorizationManagerFactory<Object> authorizationManagerFactory;

    @Bean
    public ObjectPostProcessor<AuthorizationManager<MethodInvocation>> preAuthorizeProcessor(
            ResourceServerClients clients) {
        return new ObjectPostProcessor<AuthorizationManager<MethodInvocation>>() {
            @Override
            public <O extends AuthorizationManager<MethodInvocation>> O postProcess(O object) {
                PreAuthorizeAuthorizationManager manager = (PreAuthorizeAuthorizationManager) object;

                DefaultMethodSecurityExpressionHandler expressionHandler = new DefaultMethodSecurityExpressionHandler();
                expressionHandler.setAuthorizationManagerFactory(
                        new ApiAuthorizationManagerFactory<>(appName, clients.permission()));

                manager.setExpressionHandler(expressionHandler);
                return (O) manager;
            }
        };
    }
}