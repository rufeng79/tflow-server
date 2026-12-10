package com.tflow.app.auth.server.config;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.tflow.app.auth.server.security.filter.TenantCodeAwareFilter;
import com.tflow.app.auth.server.security.filter.TenantCodeSessionFilter;
import com.tflow.app.auth.server.security.filter.FeignTenantCodeAwareFilter;
import com.tflow.app.auth.server.security.handler.AjaxAuthenticationFailureHandler;
import com.tflow.app.auth.server.security.handler.LoginAuthenticationSuccessHandler;
import com.tflow.app.auth.server.security.handler.OAuth2AuthenticationSuccessHandler;
import com.tflow.app.auth.server.security.jackson.TFlowJacksonModule;
import com.tflow.app.auth.server.security.mfa.MfaAccessDeniedHandler;
import com.tflow.app.auth.server.security.mfa.MfaAuthorizationManager;
import com.tflow.app.auth.server.security.provider.OAuth2RefreshTokenAuthenticationProvider;
import com.tflow.app.auth.server.service.SysmTenantService;
import com.tflow.app.mfa.api.feign.MfaFeignClient;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterProperties;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.jackson.SecurityJacksonModule;
import org.springframework.security.jackson.SecurityJacksonModules;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.logout.LogoutFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.web.servlet.LocaleResolver;
import tools.jackson.databind.DefaultTyping;
import tools.jackson.databind.JacksonModule;
import tools.jackson.databind.cfg.MapperBuilder;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import tools.jackson.databind.module.SimpleModule;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

import static org.springframework.security.config.Customizer.withDefaults;

@Configuration
public class OAuth2AuthorizationServerWebSecurityConfiguration {

    @Autowired
    LocaleResolver localeResolver;
    @Autowired
    MessageSource messageSource;
    @Autowired
    private OAuth2TokenGenerator<? extends OAuth2Token> tokenGenerator;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private RegisteredClientRepository clientRepository;
    @Autowired
    private MfaFeignClient mfaFeignClient;

    /**
     * OAuth2 授权相关的端点
     *
     * @param http
     * @return
     */
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    SecurityFilterChain authorizationServerSecurityFilterChain(HttpSecurity http) {

        http.oauth2AuthorizationServer((authorizationServer) -> {
            // 只处理 OAuth2 相关的端点
            http.securityMatcher(authorizationServer.getEndpointsMatcher());
            authorizationServer.oidc(withDefaults());

            // 重写了默认的 AuthenticationSuccessHandler, 是为了在 Authorization Server 授权成功后删除 Authorization Server 的 session. 否则 Resource Server 登出后会重新自动登录
            authorizationServer.authorizationEndpoint(configurer -> {
                configurer.authorizationResponseHandler(new OAuth2AuthenticationSuccessHandler());
            });

            // 我们需要在多个应用里面都能自动刷新 Token，把 provider 里面对 client id 的校验去掉
            authorizationServer.tokenEndpoint(configurer -> {
                configurer.authenticationProviders(new Consumer<List<AuthenticationProvider>>() {
                    @Override
                    public void accept(List<AuthenticationProvider> authenticationProviders) {

                        authenticationProviders.replaceAll(new UnaryOperator<AuthenticationProvider>() {
                            @Override
                            public AuthenticationProvider apply(AuthenticationProvider authenticationProvider) {
                                if (authenticationProvider instanceof org.springframework.security.oauth2.server.authorization.authentication.OAuth2RefreshTokenAuthenticationProvider) {
                                    return new OAuth2RefreshTokenAuthenticationProvider(oAuth2AuthorizationService(), tokenGenerator);
                                }
                                return authenticationProvider;
                            }
                        });
                    }
                });
            });
        });

        // 在授权端点校验 MFA
        MfaAuthorizationManager mfaAuthorizationManager = new MfaAuthorizationManager();
        http.authorizeHttpRequests((authorize) -> {
            authorize
                    .requestMatchers("/api/auth-server/oauth2/authorize").access(mfaAuthorizationManager)
                    .anyRequest().authenticated()
            ;
        });

        http.exceptionHandling((exceptions) -> exceptions
                .authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint("/auth-server/user/login"))
                .accessDeniedHandler(new MfaAccessDeniedHandler()))
        ;

        http.addFilterBefore(new TenantCodeSessionFilter(sysmTenantService), LogoutFilter.class);
        http.addFilterBefore(new FeignTenantCodeAwareFilter(sysmTenantService), LogoutFilter.class);
        http.addFilterBefore(new TenantCodeAwareFilter(sysmTenantService), LogoutFilter.class);

        return http.build();
    }


    /**
     * 登录时 MFA 的校验和第一次登录时的 MFA 注册
     *
     * @param http
     * @return
     * @throws Exception
     */
    @Bean
    @Order(SecurityFilterProperties.BASIC_AUTH_ORDER - 30)
    SecurityFilterChain mfaVerifySecurityFilterChain(HttpSecurity http) throws Exception {
        PathPatternRequestMatcher enrollMatcher = PathPatternRequestMatcher.pathPattern(
                HttpMethod.POST, "/api/auth-server/oauth2/mfa/factors/enroll");
        PathPatternRequestMatcher verifyMatcher = PathPatternRequestMatcher.pathPattern(
                HttpMethod.POST, "/api/auth-server/oauth2/mfa/totp/verify");
        OrRequestMatcher orMatcher = new OrRequestMatcher(enrollMatcher, verifyMatcher);

        http.securityMatcher(orMatcher);
        http.csrf(AbstractHttpConfigurer::disable);
        http.authorizeHttpRequests(request -> request.anyRequest().authenticated());

        return http.build();
    }

    @Autowired
    private SysmTenantService sysmTenantService;

    @Value("${spring.application.name}")
    private String appName;

    /**
     * 处理登录相关的端点
     *
     * @param http
     * @return
     */
    @Bean
    @Order(SecurityFilterProperties.BASIC_AUTH_ORDER - 10)
    SecurityFilterChain loginSecurityFilterChain(HttpSecurity http, JsonMapper jsonMapper) {

        // 目前包含了用户名密码登录，扫码登录，后续把邮箱登录和手机登录加上
        PathPatternRequestMatcher formLoginMatcher = PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/" + appName + "/login");
        PathPatternRequestMatcher otherLoginMatcher = PathPatternRequestMatcher.pathPattern("/api/" + appName + "/login/*");
        PathPatternRequestMatcher qrOperationMatcher = PathPatternRequestMatcher.pathPattern("/api/" + appName + "/qr/**");

        OrRequestMatcher orMatcher = new OrRequestMatcher(formLoginMatcher, otherLoginMatcher, qrOperationMatcher);

        http.securityMatcher(orMatcher);

        http.authorizeHttpRequests(request -> request.anyRequest().authenticated())
                .formLogin(configurer -> {
                    configurer.loginPage("/user/login") // 这个其实没什么用，只是为了不生成默认的 login page filter
                            .loginProcessingUrl("/api/" + appName + "/login")
                            .successHandler(new LoginAuthenticationSuccessHandler(jsonMapper, mfaFeignClient)) // 登录成功后重定向回之前的地址 + 写入 TOTP 校验状态
                            .failureHandler(new AjaxAuthenticationFailureHandler(jsonMapper, localeResolver, messageSource))
                    ;
                })
        ;

        http.addFilterBefore(new TenantCodeAwareFilter(sysmTenantService), LogoutFilter.class);

        return http.build();
    }

    @Bean
    public OAuth2AuthorizationService oAuth2AuthorizationService() {

        List<JacksonModule> modules = SecurityJacksonModules.getModules(OAuth2AuthorizationServerWebSecurityConfiguration.class.getClassLoader());
        modules.remove(modules.size() - 1);
        modules.add(new TFlowJacksonModule());
        applyPolymorphicTypeValidator(modules, null);

        JsonMapper jsonMapper1 = JsonMapper.builder().addModules(modules).build();

        JdbcOAuth2AuthorizationService.JsonMapperOAuth2AuthorizationRowMapper rowMapper = new JdbcOAuth2AuthorizationService.JsonMapperOAuth2AuthorizationRowMapper(clientRepository, jsonMapper1);

        JdbcOAuth2AuthorizationService authorizationService = new JdbcOAuth2AuthorizationService(jdbcTemplate, clientRepository);
        authorizationService.setAuthorizationRowMapper(rowMapper);

        return authorizationService;
    }


    private static void applyPolymorphicTypeValidator(List<JacksonModule> modules,
                                                      BasicPolymorphicTypeValidator.@Nullable Builder typeValidatorBuilder) {

        BasicPolymorphicTypeValidator.Builder builder = (typeValidatorBuilder != null) ? typeValidatorBuilder
                : BasicPolymorphicTypeValidator.builder();
        for (JacksonModule module : modules) {
            if (module instanceof SecurityJacksonModule securityModule) {
                securityModule.configurePolymorphicTypeValidator(builder);
            }
        }
        modules.add(new SimpleModule() {
            @Override
            public void setupModule(SetupContext context) {
                ((MapperBuilder<?, ?>) context.getOwner()).activateDefaultTyping(builder.build(),
                        DefaultTyping.NON_FINAL, JsonTypeInfo.As.PROPERTY);
            }
        });
    }
}