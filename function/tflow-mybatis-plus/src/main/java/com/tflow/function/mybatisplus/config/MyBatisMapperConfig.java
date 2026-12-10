package com.tflow.function.mybatisplus.config;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;

@Configuration
@MapperScan(basePackages = "com.tflow", markerInterface = BaseMapper.class)
@ConditionalOnProperty(prefix = "mybatis-plus.mapperscan", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MyBatisMapperConfig {
}
