package com.tflow.function.cache.impl;

import org.ehcache.Cache;
import org.ehcache.CacheManager;
import org.ehcache.config.CacheConfiguration;
import org.ehcache.config.builders.CacheConfigurationBuilder;
import org.ehcache.config.builders.CacheManagerBuilder;
import org.ehcache.config.builders.ResourcePoolsBuilder;
import org.ehcache.config.units.EntryUnit;
import org.ehcache.config.units.MemoryUnit;
import org.ehcache.expiry.ExpiryPolicy;
import com.tflow.function.cache.api.ICache;

import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Ehcache 实现本地缓存 ICache
 */
public class EhCacheLocalCache implements ICache {

    // 缓存管理器单例
    private static final CacheManager CACHE_MANAGER;
    // 缓存唯一命名
    private static final String CACHE_NAME = "local-eh-cache";
    // 统一使用 String key，Object value
    private final Cache<String, CacheValueWrapper> cache;

    static {
        // 全局缓存管理器初始化
        CACHE_MANAGER = CacheManagerBuilder.newCacheManagerBuilder()
                .with(CacheManagerBuilder.persistence(System.getProperty("java.io.tmpdir") + "/ehcache-data/" + UUID.randomUUID()))
                .build(true);
    }

    public EhCacheLocalCache() {
        // 自定义缓存配置：最大条目 10w，堆内存限制 128MB
        ResourcePoolsBuilder resourcePools = ResourcePoolsBuilder.newResourcePoolsBuilder()
                .heap(100000, EntryUnit.ENTRIES)
                .offheap(50, MemoryUnit.MB);

        CacheConfiguration<String, CacheValueWrapper> config = CacheConfigurationBuilder
                .newCacheConfigurationBuilder(String.class, CacheValueWrapper.class, resourcePools)
                // 自定义过期策略，支持动态修改过期时间
                .withExpiry(new DynamicTtlExpiry())
                .build();

        Cache<String, CacheValueWrapper> exist = CACHE_MANAGER.getCache(CACHE_NAME, String.class, CacheValueWrapper.class);

        // 不存在则创建缓存实例
        if (exist == null) {
            CACHE_MANAGER.createCache(CACHE_NAME, config);
        }
        this.cache = CACHE_MANAGER.getCache(CACHE_NAME, String.class, CacheValueWrapper.class);
    }

    // 包装实体：存放真正值 + 过期毫秒时间戳；-1=永久不过期
    public static class CacheValueWrapper implements java.io.Serializable {
        private Object value;
        /**
         * 过期绝对时间戳（ms），-1=永久有效
         */
        private long expireAtMs;

        public CacheValueWrapper(Object value, long expireAtMs) {
            this.value = value;
            this.expireAtMs = expireAtMs;
        }

        public Object getValue() {
            return value;
        }

        public long getExpireAtMs() {
            return expireAtMs;
        }

        public void setExpireAtMs(long expireAtMs) {
            this.expireAtMs = expireAtMs;
        }
    }

    // 自定义Ehcache过期策略：读取当前包装类内的过期时间动态判断过期
    public static class DynamicTtlExpiry implements ExpiryPolicy<String, CacheValueWrapper> {
        @Override
        public Duration getExpiryForCreation(String key, CacheValueWrapper value) {
            long expireAt = value.getExpireAtMs();
            if (expireAt == -1) {
                return Duration.ofNanos(Long.MAX_VALUE);
            }
            long now = System.currentTimeMillis();
            long remainMs = expireAt - now;
            if (remainMs <= 0) {
                return Duration.ZERO;
            }
            return Duration.ofMillis(remainMs);
        }

        @Override
        public Duration getExpiryForAccess(String key, Supplier<? extends CacheValueWrapper> supplier) {
            return null;
        }

        @Override
        public Duration getExpiryForUpdate(String key, Supplier<? extends CacheValueWrapper> supplier, CacheValueWrapper newValue) {
            return getExpiryForCreation(key, newValue);
        }
    }

    // ===================================== ICache 接口实现 =====================================

    @Override
    @SuppressWarnings("unchecked")
    public void hSet(String key, String field, Object value) {
        CacheValueWrapper wrapper = cache.get(key);
        Map<String, String> hash;
        long expireAt;
        if (wrapper == null) {
            hash = new LinkedHashMap<>();
            expireAt = -1;
        } else {
            Object current = wrapper.getValue();
            hash = current instanceof Map<?, ?> map
                    ? new LinkedHashMap<>((Map<String, String>) map)
                    : new LinkedHashMap<>();
            // 增量写不改变过期时间
            expireAt = wrapper.getExpireAtMs();
        }
        hash.put(field, value == null ? null : String.valueOf(value));
        cache.put(key, new CacheValueWrapper(hash, expireAt));
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T hGet(String key, String field) {
        CacheValueWrapper wrapper = cache.get(key);
        if (wrapper == null || !(wrapper.getValue() instanceof Map<?, ?> hash)) {
            return null;
        }
        return (T) hash.get(field);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, String> hGetAll(String key) {
        CacheValueWrapper wrapper = cache.get(key);
        if (wrapper == null || !(wrapper.getValue() instanceof Map<?, ?> hash)) {
            return Collections.emptyMap();
        }
        return new LinkedHashMap<>((Map<String, String>) hash);
    }

    @Override
    public void hDel(String key, String... fields) {
        if (fields == null || fields.length == 0) {
            return;
        }
        CacheValueWrapper wrapper = cache.get(key);
        if (wrapper == null || !(wrapper.getValue() instanceof Map<?, ?> current)) {
            return;
        }
        Map<String, String> hash = new LinkedHashMap<>();
        current.forEach((field, value) -> hash.put(String.valueOf(field), value == null ? null : String.valueOf(value)));
        for (String field : fields) {
            hash.remove(field);
        }
        cache.put(key, new CacheValueWrapper(hash, wrapper.getExpireAtMs()));
    }

    @Override
    public void set(String key, Object value) {
        // expireAtMs=-1 永久有效
        cache.put(key, new CacheValueWrapper(value, -1));
    }

    @Override
    public void setEx(String key, Object value, long expireTime, TimeUnit timeUnit) {
        long ms = timeUnit.toMillis(expireTime);
        long expireAt = System.currentTimeMillis() + ms;
        cache.put(key, new CacheValueWrapper(value, expireAt));
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T get(String key) {
        CacheValueWrapper wrapper = cache.get(key);
        if (wrapper == null) {
            return null;
        }
        return (T) wrapper.getValue();
    }

    @Override
    public void del(String key) {
        cache.remove(key);
    }

    @Override
    public boolean exists(String key) {
        return cache.containsKey(key);
    }

    @Override
    public boolean expire(String key, long expireTime, TimeUnit timeUnit) {
        CacheValueWrapper wrapper = cache.get(key);
        if (wrapper == null) {
            return false;
        }
        // 修改过期时间戳
        long ms = timeUnit.toMillis(expireTime);
        long newExpireAt = System.currentTimeMillis() + ms;
        wrapper.setExpireAtMs(newExpireAt);
        // 更新缓存触发Ehcache重新加载过期策略
        cache.put(key, wrapper);
        return true;
    }

    @Override
    public long ttl(String key) {
        CacheValueWrapper wrapper = cache.get(key);
        if (wrapper == null) {
            // key不存在 / 已过期
            return -2;
        }
        long expireAt = wrapper.getExpireAtMs();
        if (expireAt == -1) {
            // 永久有效
            return -1;
        }
        long now = System.currentTimeMillis();
        long remain = expireAt - now;
        return Math.max(remain, 0);
    }

    @Override
    public void clear() {
        cache.clear();
    }

    /**
     * 程序关闭销毁缓存管理器
     */
    public static void close() {
        if (CACHE_MANAGER != null) {
            CACHE_MANAGER.close();
        }
    }
}