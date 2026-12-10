package com.tflow.function.cache.impl;

import com.tflow.function.cache.api.ICache;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Redis 实现分布式缓存 ICache
 */
public class RedisCache implements ICache {

    private final StringRedisTemplate redisTemplate;

    public RedisCache(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public void hSet(String key, String field, Object value) {
        redisTemplate.opsForHash().put(key, field, String.valueOf(value));
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T hGet(String key, String field) {
        Object value = redisTemplate.opsForHash().get(key, field);
        return (T) value;
    }

    @Override
    public Map<String, String> hGetAll(String key) {
        Map<Object, Object> entries = redisTemplate.opsForHash().entries(key);
        if (entries == null || entries.isEmpty()) {
            return Map.of();
        }
        Map<String, String> result = new LinkedHashMap<>(entries.size());
        entries.forEach((field, value) -> {
            if (field != null) {
                result.put(String.valueOf(field), value == null ? null : String.valueOf(value));
            }
        });
        return result;
    }

    @Override
    public void hDel(String key, String... fields) {
        if (fields == null || fields.length == 0) {
            return;
        }
        redisTemplate.opsForHash().delete(key, (Object[]) fields);
    }

    @Override
    public void set(String key, Object value) {
        redisTemplate.opsForValue().set(key, String.valueOf(value));
    }

    @Override
    public void setEx(String key, Object value, long expireTime, TimeUnit timeUnit) {
        redisTemplate.opsForValue().set(key, String.valueOf(value), expireTime, timeUnit);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T get(String key) {
        String val = redisTemplate.opsForValue().get(key);
        return (T) val;
    }

    @Override
    public void del(String key) {
        redisTemplate.delete(key);
    }

    @Override
    public boolean exists(String key) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(key));
    }

    @Override
    public boolean expire(String key, long expireTime, TimeUnit timeUnit) {
        return Boolean.TRUE.equals(redisTemplate.expire(key, expireTime, timeUnit));
    }

    @Override
    public long ttl(String key) {
        Long ttl = redisTemplate.getExpire(key, TimeUnit.MILLISECONDS);
        return ttl == null ? -2 : ttl;
    }

    @Override
    public void clear() {

    }
}
