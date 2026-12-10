package com.tflow.function.mybatisplus.helper;

import com.tflow.function.mybatisplus.annot.DataPerm;
import com.tflow.function.mybatisplus.bo.DataPermStrategy;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数据权限注解的缓存 —— 启动时把每个 Mapper 的注解翻译成 {@link DataPermStrategy}，
 * 查询时按 {@code mappedStatementId} 直接查表，避免每次都反射。
 *
 * <p>缓存 key 有两种：Mapper 类名（接口级注解）、{@code 类名.方法名}（方法级注解）。
 */
public abstract class DataPermHelper {

    /**
     * 类名 / 类名.方法名 → 策略
     */
    private static final Map<String, DataPermStrategy> STRATEGY_CACHE = new ConcurrentHashMap<>();

    private DataPermHelper() {
    }

    /**
     * 初始化一个 Mapper 的注解缓存 —— 由 {@code MapperDataPermListener} 在启动时对每个 Mapper 调一次
     */
    public static void initSqlParserInfoCache(Class<?> mapperClass) {
        DataPerm classAnno = mapperClass.getAnnotation(DataPerm.class);
        DataPermStrategy classStrategy = classAnno == null ? null : toStrategy(classAnno);
        String className = mapperClass.getName();
        if (classStrategy != null) {
            STRATEGY_CACHE.put(className, classStrategy);
        }

        for (Method method : mapperClass.getMethods()) {
            DataPerm methodAnno = method.getAnnotation(DataPerm.class);
            if (methodAnno == null) {
                continue;
            }
            DataPermStrategy methodStrategy = toStrategy(methodAnno);
            STRATEGY_CACHE.put(className + "." + method.getName(),
                    classStrategy == null ? methodStrategy : classStrategy.mergeWith(methodStrategy));
        }
    }

    /**
     * 按 {@code mappedStatementId} 取策略 —— 方法级没有就退回接口级
     *
     * @param mappedStatementId 形如 {@code com.tflow...SysmUserMapper.selectList}
     */
    public static DataPermStrategy getDataPermStrategy(String mappedStatementId) {
        if (mappedStatementId == null || mappedStatementId.isBlank()) {
            return null;
        }
        DataPermStrategy strategy = STRATEGY_CACHE.get(mappedStatementId);
        if (strategy != null) {
            return strategy;
        }
        int lastDot = mappedStatementId.lastIndexOf('.');
        if (lastDot <= 0) {
            return null;
        }
        return STRATEGY_CACHE.get(mappedStatementId.substring(0, lastDot));
    }

    private static DataPermStrategy toStrategy(DataPerm dataPerm) {
        return new DataPermStrategy(
                trimToNull(dataPerm.permCode()),
                trimToNull(dataPerm.deptColumn()),
                trimToNull(dataPerm.userColumn()),
                trimToNull(dataPerm.table()));
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
