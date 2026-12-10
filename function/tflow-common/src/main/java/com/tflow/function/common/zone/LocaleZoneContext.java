package com.tflow.function.common.zone;

import java.time.ZoneId;
import java.util.Locale;

/**
 * 线程上下文存储当前请求时区和Locale 配合拦截器从请求头 X-Timezone 读取时区
 */
public class LocaleZoneContext {
    
    // ThreadLocal 绑定单个请求线程，请求结束必须remove，避免线程池复用串数据&内存泄漏
    private static final ThreadLocal<ZoneId> ZONE_HOLDER = new ThreadLocal<>();
    
    private static final ThreadLocal<Locale> LOCALE_HOLDER = new ThreadLocal<>();
    
    public static final String TIME_ZONE_HEADER_NAME = "X-Timezone";
    
    /**
     * 设置当前请求线程时区
     */
    public static void setZone(ZoneId zoneId) {
        if (zoneId == null) {
            ZONE_HOLDER.remove();
            return;
        }
        ZONE_HOLDER.set(zoneId);
    }
    
    /**
     * 获取当前线程时区，取不到返回默认Asia/Shanghai
     */
    public static ZoneId getZone() {
        return ZONE_HOLDER.get();
    }
    
    /**
     * 清除当前线程上下文（必须在afterCompletion执行）
     */
    public static void clearZone() {
        ZONE_HOLDER.remove();
    }
    
    /**
     * 直接根据字符串时区ID设置（拦截器方便调用）
     */
    public static void setZoneById(String zoneIdStr) {
        if (zoneIdStr == null || zoneIdStr.isBlank()) {
            clearZone();
            return;
        }
        ZoneId zoneId = ZoneId.of(zoneIdStr.trim());
        setZone(zoneId);
    }
    
    /**
     * 设置当前请求线程Locale
     */
    public static void setLocale(Locale locale) {
        if (locale == null) {
            LOCALE_HOLDER.remove();
            return;
        }
        LOCALE_HOLDER.set(locale);
    }
    
    /**
     * 获取当前线程Locale
     */
    public static Locale getLocale() {
        return LOCALE_HOLDER.get();
    }
    
    /**
     * 清除当前线程上下文（必须在afterCompletion执行）
     */
    public static void clearLocale() {
        LOCALE_HOLDER.remove();
    }
    
    /**
     * 清除所有上下文（时区+Locale）
     */
    public static void clearAll() {
        clearZone();
        clearLocale();
    }
}
