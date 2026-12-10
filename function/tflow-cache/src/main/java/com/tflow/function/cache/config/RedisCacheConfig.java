package com.tflow.function.cache.config;

import com.tflow.function.cache.api.ICache;
import com.tflow.function.cache.impl.RedisCache;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;

@Configuration
@ConditionalOnClass(StringRedisTemplate.class)
public class RedisCacheConfig {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 注册 Redis 实现的分布式缓存
     * 注意：需要确保 StringRedisTemplate Bean 已配置
     */
    @Bean
    @Primary
    public ICache redisCache() {
        return new RedisCache(stringRedisTemplate);
    }
}
