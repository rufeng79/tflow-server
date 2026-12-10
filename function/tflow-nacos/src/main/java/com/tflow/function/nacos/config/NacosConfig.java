package com.tflow.function.nacos.config;

import com.tflow.function.common.yml.YamlPropertySourceFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;

@Configuration
@PropertySource(value = "classpath:nacos.yml", factory = YamlPropertySourceFactory.class)
public class NacosConfig {

}
