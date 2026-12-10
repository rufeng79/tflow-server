package com.tflow.function.cache.config;

import com.tflow.function.cache.api.ICache;
import com.tflow.function.cache.impl.EhCacheLocalCache;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CacheConfig {

    @Bean
    public ICache cache() {
        return new EhCacheLocalCache();
    }
}
