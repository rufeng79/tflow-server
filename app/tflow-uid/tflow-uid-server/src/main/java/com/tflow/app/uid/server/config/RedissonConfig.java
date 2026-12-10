package com.tflow.app.uid.server.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Redisson 客户端 —— 仅用于 uid 分配的分布式锁和实例独占锁。
 *
 * <p>连接参数复用 {@code spring.data.redis.*}，与 sys-server 的 RedissonConfig 保持一致；
 * 实际值可由 Nacos 上的 uid-server.yml 覆盖。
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
