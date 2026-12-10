package com.tflow.app.auth.server.config;

import com.tflow.app.auth.server.security.repository.DaoUserDetailsManager;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.observation.DefaultMeterObservationHandler;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.handler.DefaultTracingObservationHandler;
import io.micrometer.tracing.handler.PropagatingReceiverTracingObservationHandler;
import io.micrometer.tracing.handler.PropagatingSenderTracingObservationHandler;
import io.micrometer.tracing.propagation.Propagator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.support.ContextPropagatingTaskDecorator;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class CommonSecurityConfig {

    @Bean
    public Customizer<HttpSecurity> csrf() {

        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(16);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("trace-async-");
        // 【关键】上下文传播装饰器，自动捕获 Observation、TraceContext、MDC
        executor.setTaskDecorator(new ContextPropagatingTaskDecorator());

        return (http) -> {
            http.csrf(AbstractHttpConfigurer::disable);
        };
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    public UserDetailsService userDetailsService() {
        return new DaoUserDetailsManager();
    }

    public static void main(String[] args) {
        Tracer tracer = Tracer.NOOP;
        Propagator propagator = Propagator.NOOP;

        MeterRegistry meterRegistry = new SimpleMeterRegistry();

        ObservationRegistry registry = ObservationRegistry.create();
        registry.observationConfig()
                .observationHandler(new DefaultMeterObservationHandler(meterRegistry))
                .observationHandler(new ObservationHandler.FirstMatchingCompositeObservationHandler(
                        new PropagatingSenderTracingObservationHandler<>(tracer, propagator),
                        new PropagatingReceiverTracingObservationHandler<>(tracer, propagator),
                        new DefaultTracingObservationHandler(tracer)));

        Observation observation = Observation.start("my.operation", registry)
                .contextualName("This name is more readable - we can reuse it for e.g. spans")
                .lowCardinalityKeyValue("this.tag", "will end up as a meter tag and a span tag")
                .highCardinalityKeyValue("but.this.tag", "will end up as a span tag only");

        try (Observation.Scope scope = observation.openScope()) {
            // your ccde
        } finally {
            observation.stop();
        }
    }
}
