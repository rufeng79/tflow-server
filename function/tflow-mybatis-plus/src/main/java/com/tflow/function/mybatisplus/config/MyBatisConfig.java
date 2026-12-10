package com.tflow.function.mybatisplus.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.DataPermissionInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.tflow.function.common.yml.YamlPropertySourceFactory;
import com.tflow.function.mybatisplus.handler.CommonMetaObjectHandler;
import com.tflow.function.mybatisplus.handler.DataPermissionHandler;
import com.tflow.function.mybatisplus.handler.TenantHandler;
import com.tflow.function.mybatisplus.interceptor.QueryTenantLineInnerInterceptor;
import com.tflow.function.mybatisplus.interceptor.UpdateTenantLineInnerInterceptor;
import com.tflow.function.mybatisplus.spi.DataPermProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;

@Configuration
@PropertySource(value = "classpath:mybatis.yml", factory = YamlPropertySourceFactory.class)
public class MyBatisConfig {
    /**
     * 添加分页插件
     */
    @Bean
    @ConditionalOnProperty(value = "tflow.mybatis.interceptor.enabled", havingValue = "true", matchIfMissing = true)
    public MybatisPlusInterceptor mybatisPlusInterceptor(DataPermissionHandler dataPermissionHandler) {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();

        QueryTenantLineInnerInterceptor queryTenantInterceptor = new QueryTenantLineInnerInterceptor((new TenantHandler()));
        interceptor.addInnerInterceptor(queryTenantInterceptor);

        UpdateTenantLineInnerInterceptor updateTenantInterceptor = new UpdateTenantLineInnerInterceptor((new TenantHandler()));
        interceptor.addInnerInterceptor(updateTenantInterceptor);

        // 数据权限：按 Mapper 上的 @DataPerm 追加过滤条件。放在租户拦截器之后、分页之前
        interceptor.addInnerInterceptor(new DataPermissionInterceptor(dataPermissionHandler));

        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL)); // 如果配置多个插件, 切记分页最后添加
        // 如果有多数据源可以不配具体类型, 否则都建议配上具体的 DbType
        return interceptor;
    }

    @Bean
    public CommonMetaObjectHandler commonMetaObjectHandler() {
        return new CommonMetaObjectHandler();
    }

    /**
     * 数据权限 SQL 改写器 —— 解析器（{@link DataPermProvider}）由业务模块提供，取不到就放行
     */
    @Bean
    public DataPermissionHandler dataPermissionHandler(ObjectProvider<DataPermProvider> dataPermProvider) {
        return new DataPermissionHandler(dataPermProvider);
    }
}
