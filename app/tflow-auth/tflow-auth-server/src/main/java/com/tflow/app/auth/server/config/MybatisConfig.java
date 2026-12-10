package com.tflow.app.auth.server.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

import javax.sql.DataSource;

@Configuration
@MapperScan(value = "com.tflow.app.auth.server.mapper", sqlSessionFactoryRef = "externalSqlSessionFactory")
public class MybatisConfig {

    @Bean
    public SqlSessionFactory externalSqlSessionFactory(@Qualifier("externalDataSource") DataSource externalDataSource) throws Exception {

        MybatisPlusInterceptor pageInterceptor = new MybatisPlusInterceptor();
        pageInterceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL)); // 如果配置多个插件, 切记分页最后添加

        MybatisSqlSessionFactoryBean bean = new MybatisSqlSessionFactoryBean();
        bean.setDataSource(externalDataSource);
        bean.addPlugins(pageInterceptor);
        // 配置MP分页插件、mapperLocation、typeAlias等
        return bean.getObject();
    }
}
