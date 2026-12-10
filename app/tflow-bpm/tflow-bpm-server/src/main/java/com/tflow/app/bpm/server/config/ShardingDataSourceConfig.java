package com.tflow.app.bpm.server.config;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;
import com.tflow.app.bpm.server.support.sharding.QuarterShardingAlgorithm;
import com.tflow.app.bpm.server.support.sharding.ShardingTables;
import com.tflow.app.bpm.server.support.sharding.TenantModShardingAlgorithm;
import com.tflow.function.mybatisplus.handler.CommonMetaObjectHandler;
import com.zaxxer.hikari.HikariDataSource;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.shardingsphere.driver.api.ShardingSphereDataSourceFactory;
import org.apache.shardingsphere.infra.algorithm.core.config.AlgorithmConfiguration;
import org.apache.shardingsphere.infra.config.rule.RuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.ShardingRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingTableReferenceRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingTableRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.strategy.sharding.StandardShardingStrategyConfiguration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * 把物理数据源包成 ShardingSphere 数据源，作为全局唯一的 {@link DataSource}。
 *
 * <p><b>为什么不给 Flowable 单独留一个数据源：</b>流程启动这一个动作会同时写
 * {@code ACT_RU_*} 和 {@code bpm_ru_*}，两者必须在同一个连接、同一个事务里。
 * 拆成两个 DataSource bean 就等于两个连接、两个事务，中间失败会留下
 * 「引擎里有流程、业务表没实例」这种对不上的数据。所以 Flowable 的表也一起交给
 * ShardingSphere —— 它们没配分片规则，会按单表原样路由到 {@code ds}。
 *
 * <p>没引 {@code shardingsphere-jdbc-spring-boot-starter}：它依赖的自动配置是
 * Spring Boot 3 的形态，在 4.x 上不保证能装起来。这里直接用
 * {@link ShardingSphereDataSourceFactory} 手工搭，Spring 只负责把它注册成 bean。
 *
 * <p>物理连接池的其余参数走 Hikari 默认值：{@code spring.datasource.hikari.*}
 * 这一段不再生效，改池大小请用 {@code bpm.sharding.maximum-pool-size}。
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ShardingProperties.class)
public class ShardingDataSourceConfig {

    /**
     * 分片算法在配置里的名字（不是 SPI type，SPI type 在算法类上）
     */
    private static final String TENANT_ALGORITHM = "bpm_tenant_mod";
    private static final String QUARTER_ALGORITHM = "bpm_quarter";

    /**
     * 逻辑数据源名，单库部署固定一个
     */
    private static final String DATA_SOURCE_NAME = "ds";


    @Bean
    @Primary
    public SqlSessionFactory normalSqlSessionFactory(@Qualifier("normalDataSource") DataSource normalDataSource,
                                                     MybatisPlusInterceptor mybatisPlusInterceptor,
                                                     CommonMetaObjectHandler commonMetaObjectHandler) throws Exception {
        MybatisSqlSessionFactoryBean factoryBean = new MybatisSqlSessionFactoryBean();
        factoryBean.setDataSource(normalDataSource);

        // mapper xml 路径
        Resource[] resources = new PathMatchingResourcePatternResolver().getResources("classpath:mapper/**/*.xml");
        factoryBean.setMapperLocations(resources);

        // MyBatis 配置
        MybatisConfiguration mybatisConfig = new MybatisConfiguration();
        mybatisConfig.setMapUnderscoreToCamelCase(true); // 下划线转驼峰
        mybatisConfig.setLogImpl(org.apache.ibatis.logging.stdout.StdOutImpl.class);
        factoryBean.setConfiguration(mybatisConfig);

        // ========== 重点：设置 MetaObjectHandler ==========
        GlobalConfig globalConfig = new GlobalConfig();
        // 把自动填充处理器塞进去
        globalConfig.setMetaObjectHandler(commonMetaObjectHandler);
        // 可选：DbConfig 逻辑删除、主键策略等
        GlobalConfig.DbConfig dbConfig = new GlobalConfig.DbConfig();
        globalConfig.setDbConfig(dbConfig);
        factoryBean.setGlobalConfig(globalConfig);

        // 全局插件：分页插件、乐观锁等
        factoryBean.setPlugins(mybatisPlusInterceptor);

        return factoryBean.getObject();
    }

    @Bean
    public SqlSessionFactory shardingSqlSessionFactory(@Qualifier("shardingDataSource") DataSource shardingDataSource,
                                                       MybatisPlusInterceptor mybatisPlusInterceptor,
                                                       CommonMetaObjectHandler commonMetaObjectHandler,
                                                       IdentifierGenerator identifierGenerator) throws Exception {
        MybatisSqlSessionFactoryBean factoryBean = new MybatisSqlSessionFactoryBean();
        factoryBean.setDataSource(shardingDataSource);

        // mapper xml 路径
        Resource[] resources = new PathMatchingResourcePatternResolver().getResources("classpath:mapper/**/*.xml");
        factoryBean.setMapperLocations(resources);

        // MyBatis 配置
        MybatisConfiguration mybatisConfig = new MybatisConfiguration();
        mybatisConfig.setMapUnderscoreToCamelCase(true); // 下划线转驼峰
        mybatisConfig.setLogImpl(org.apache.ibatis.logging.stdout.StdOutImpl.class);
        factoryBean.setConfiguration(mybatisConfig);

        // ========== 重点：设置 MetaObjectHandler ==========
        GlobalConfig globalConfig = new GlobalConfig();
        // 把自动填充处理器塞进去
        globalConfig.setMetaObjectHandler(commonMetaObjectHandler);
        globalConfig.setIdentifierGenerator(identifierGenerator);
        // 可选：DbConfig 逻辑删除、主键策略等
        GlobalConfig.DbConfig dbConfig = new GlobalConfig.DbConfig();
        globalConfig.setDbConfig(dbConfig);
        factoryBean.setGlobalConfig(globalConfig);

        // 全局插件：分页插件、乐观锁等
        factoryBean.setPlugins(mybatisPlusInterceptor);

        return factoryBean.getObject();
    }

    @Bean
    @Primary
    public DataSource normalDataSource(
            ShardingProperties properties,
            @Value("${spring.datasource.url}") String url,
            @Value("${spring.datasource.username}") String username,
            @Value("${spring.datasource.password:}") String password,
            @Value("${spring.datasource.driver-class-name:com.mysql.cj.jdbc.Driver}") String driverClassName)
            throws SQLException {

        HikariDataSource physical = new HikariDataSource();
        physical.setJdbcUrl(url);
        physical.setUsername(username);
        physical.setPassword(password);
        physical.setDriverClassName(driverClassName);
        physical.setPoolName("bpm-normal");

        return physical;
    }

    @Bean
    public DataSource shardingDataSource(
            ShardingProperties properties,
            @Value("${spring.datasource.url}") String url,
            @Value("${spring.datasource.username}") String username,
            @Value("${spring.datasource.password:}") String password,
            @Value("${spring.datasource.driver-class-name:com.mysql.cj.jdbc.Driver}") String driverClassName)
            throws SQLException {

        HikariDataSource physical = new HikariDataSource();
        physical.setJdbcUrl(url);
        physical.setUsername(username);
        physical.setPassword(password);
        physical.setDriverClassName(driverClassName);
        physical.setMaximumPoolSize(properties.getMaximumPoolSize());
        physical.setPoolName("bpm-sharding");

        Map<String, DataSource> dataSources = Map.of(DATA_SOURCE_NAME, physical);
        return ShardingSphereDataSourceFactory.createDataSource(
                dataSources, List.<RuleConfiguration>of(shardingRule(properties)), new Properties());
    }

    /**
     * 组装分片规则。包级可见是为了让单测直接断言「十张表、两个算法、一个绑定组」——
     * 真正建 DataSource 需要连库，而规则配错在启动时才会炸，测一层更早暴露。
     */
    static ShardingRuleConfiguration shardingRule(final ShardingProperties properties) {
        ShardingRuleConfiguration rule = new ShardingRuleConfiguration();

        Map<String, AlgorithmConfiguration> algorithms = new HashMap<>(2);
        Properties tenantProps = new Properties();
        tenantProps.setProperty("modulus", String.valueOf(properties.getTenantModulus()));
        algorithms.put(TENANT_ALGORITHM,
                new AlgorithmConfiguration(TenantModShardingAlgorithm.TYPE, tenantProps));
        algorithms.put(QUARTER_ALGORITHM,
                new AlgorithmConfiguration(QuarterShardingAlgorithm.TYPE, new Properties()));
        rule.setShardingAlgorithms(algorithms);

        List<ShardingTableRuleConfiguration> tables = new ArrayList<>();
        // RU：bpm_ru_xxx_$->{0..2}，按 tenant_id 取模
        String ruNodes = DATA_SOURCE_NAME + ".$LOGIC$_$->{0.." + (properties.getTenantModulus() - 1) + "}";
        for (String logicTable : ShardingTables.RU_TABLES) {
            ShardingTableRuleConfiguration table = new ShardingTableRuleConfiguration(
                    logicTable, ruNodes.replace("$LOGIC$", logicTable));
            table.setTableShardingStrategy(new StandardShardingStrategyConfiguration(
                    ShardingTables.RU_SHARDING_COLUMN, TENANT_ALGORITHM));
            tables.add(table);
        }

        // HIS：bpm_his_xxx_$->{2024..2035}q$->{1..4}，按完成时间落在哪个季度
        String hisPattern = DATA_SOURCE_NAME + ".$LOGIC$_$->{" + properties.getHisFromYear()
                + ".." + properties.getHisToYear() + "}q$->{1..4}";
        for (String logicTable : ShardingTables.HIS_TABLES) {
            ShardingTableRuleConfiguration table = new ShardingTableRuleConfiguration(
                    logicTable, hisPattern.replace("$LOGIC$", logicTable));
            table.setTableShardingStrategy(new StandardShardingStrategyConfiguration(
                    ShardingTables.hisShardingColumn(logicTable), QUARTER_ALGORITHM));
            tables.add(table);
        }

        rule.setTables(tables);

        // 五张 RU 表绑成一组：JOIN 时用同一个分片，而不是 3 × 3 组合各跑一遍。
        // 前提是分片键和算法完全一致（都是 tenant_id 取模三张），改这里之前先确认这一点。
        rule.setBindingTableGroups(List.of(new ShardingTableReferenceRuleConfiguration(
                "bpm_ru_group", String.join(",", ShardingTables.RU_TABLES))));

        return rule;
    }
}
