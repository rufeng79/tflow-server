package com.tflow.web.initializer;

import org.jspecify.annotations.NonNull;
import org.springframework.boot.SpringApplicationRunListener;
import org.springframework.boot.bootstrap.ConfigurableBootstrapContext;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

public class BeanOverrideListener implements SpringApplicationRunListener {

    @Override
    public void environmentPrepared(@NonNull ConfigurableBootstrapContext bootstrapContext, ConfigurableEnvironment environment) {
        MapPropertySource propertySource = new MapPropertySource("bean-override-props",
                Map.of("spring.main.allow-bean-definition-overriding", "true"));
        environment.getPropertySources().addFirst(propertySource);
    }
}