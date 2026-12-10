package com.tflow.app.bpm.server.config;

import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import com.tflow.app.uid.api.feign.UidFeignClient;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ShardingMyBatisConfig {

    @Configuration
    @MapperScan(value = "com.tflow.app.bpm.server.mapper.normal", sqlSessionFactoryRef = "normalSqlSessionFactory")
    public static class NormalMapperConfig {

    }

    @Configuration
    @MapperScan(value = "com.tflow.app.bpm.server.mapper.sharding", sqlSessionFactoryRef = "shardingSqlSessionFactory")
    public static class ShardingMapperConfig {

    }

    @Bean
    public IdentifierGenerator idGenerator(UidFeignClient uidFeignClient) {
        return (entity) -> uidFeignClient.getUid();
    }
}
