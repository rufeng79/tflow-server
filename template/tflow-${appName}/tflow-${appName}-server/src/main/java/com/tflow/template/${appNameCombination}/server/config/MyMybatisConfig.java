package com.tflow.template.${appNameCombination}.server.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.DataPermissionInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.tflow.function.mybatisplus.handler.DataPermissionHandler;
import com.tflow.function.mybatisplus.handler.TenantHandler;
import com.tflow.function.mybatisplus.interceptor.QueryTenantLineInnerInterceptor;
import com.tflow.function.mybatisplus.interceptor.UpdateTenantLineInnerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MyMybatisConfig {

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor(DataPermissionHandler dataPermissionHandler) {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();

        // 数据权限：按 Mapper 上的 @DataPerm 追加过滤条件。放在租户拦截器之后、分页之前
        interceptor.addInnerInterceptor(new DataPermissionInterceptor(dataPermissionHandler));

        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL)); // 如果配置多个插件, 切记分页最后添加
        // 如果有多数据源可以不配具体类型, 否则都建议配上具体的 DbType
        return interceptor;
    }
}
