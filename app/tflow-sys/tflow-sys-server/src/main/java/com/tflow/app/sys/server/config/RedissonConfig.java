package com.tflow.app.sys.server.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Redisson 客户端 —— 只给「缓存回源」当分布式锁用。
 *
 * <p><b>为什么不用 redisson-spring-boot-starter：</b>本仓库是 Spring Boot 4
 * （Spring Data Redis 4.x），starter 自带的 {@code redisson-spring-data-*} 适配层版本对不上；
 * 而这里只需要 {@code RLock}，直接用核心包 + 手工配置最省事，也不影响
 * {@code StringRedisTemplate} / Spring Session 那套既有配置。
 *
 * <p>连接参数复用 {@code spring.data.redis.*} —— 和 ICache 连的是同一个 Redis。
 */
@Configuration
public class RedissonConfig {

    @Bean(destroyMethod = "shutdown")
    public RedissonClient redissonClient(
            @Value("${spring.data.redis.host:127.0.0.1}") String host,
            @Value("${spring.data.redis.port:6379}") int port,
            @Value("${spring.data.redis.password:}") String password,
            @Value("${spring.data.redis.database:0}") int database) {
        Config config = new Config();
        config.useSingleServer()
                .setAddress("redis://" + host + ":" + port)
                .setDatabase(database)
                // 空密码要传 null：传空串 Redisson 会拿空串去 AUTH
                .setPassword(password == null || password.isBlank() ? null : password);
        return Redisson.create(config);
    }
}
