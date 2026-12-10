package com.tflow.function.mybatisplus.listener;

import com.tflow.function.mybatisplus.helper.DataPermHelper;
import org.apache.ibatis.session.SqlSessionFactory;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplicationRunListener;
import org.springframework.context.ConfigurableApplicationContext;

import java.time.Duration;

/**
 * 启动完成后把「哪些 Mapper / 方法标了 {@code @DataPerm}」一次性扫进缓存。
 *
 * <p>放在这里而不是懒加载，是为了让第一个请求不用付反射的代价。
 *
 * <p>注册方式见 {@code META-INF/spring.factories}。
 */
public class MapperDataPermListener implements SpringApplicationRunListener {

    private static final Logger log = LoggerFactory.getLogger(MapperDataPermListener.class);

    @Override
    public void started(ConfigurableApplicationContext context, @Nullable Duration timeTaken) {
        // 可能不止一个 SqlSessionFactory（比如 auth 服务有自己的外部库），逐个扫一遍
        try {
            context.getBeanProvider(SqlSessionFactory.class).orderedStream()
                    .map(SqlSessionFactory::getConfiguration)
                    .forEach(configuration -> configuration.getMapperRegistry().getMappers()
                            .forEach(DataPermHelper::initSqlParserInfoCache));
        } catch (Exception e) {
            // 扫注解失败不该拦住应用启动 —— 拦截器拿不到策略时本来就是放行
            log.warn("初始化数据权限注解缓存失败，数据权限将不生效", e);
        }
    }
}
