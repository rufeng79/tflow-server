package com.tflow.function.cache.api;

import java.util.Map;
import java.util.concurrent.TimeUnit;

public interface ICache {

    // ====================== Hash ======================

    /**
     * 往 hash 里写一个字段（key 不存在时自动创建）
     *
     * <p>已存在 key 的过期时间保持不变 —— 增量写不该把整个 hash 变成永不过期。
     */
    void hSet(String key, String field, Object value);

    /**
     * 读 hash 里的一个字段，不存在返回 {@code null}
     */
    <T> T hGet(String key, String field);

    /**
     * 读整个 hash；key 不存在时返回空 map
     */
    Map<String, String> hGetAll(String key);

    /**
     * 删除 hash 里的若干字段
     */
    void hDel(String key, String... fields);

    // ====================== 基础String KV ======================

    /**
     * 存入key，无过期时间
     */
    void set(String key, Object value);

    /**
     * set + 指定过期时间
     *
     * @param expireTime 过期时长
     * @param timeUnit   单位 SECONDS/MILLISECONDS
     */
    void setEx(String key, Object value, long expireTime, TimeUnit timeUnit);


    /**
     * 获取值，过期自动返回null
     */
    <T> T get(String key);

    /**
     * 删除key
     */
    void del(String key);

    /**
     * 判断key是否存在（未过期）
     */
    boolean exists(String key);

    // ====================== 过期时间控制 ======================

    /**
     * 给已有key设置过期时间
     */
    boolean expire(String key, long expireTime, TimeUnit timeUnit);


    /**
     * 查询剩余过期时间
     *
     * @return >0剩余毫秒；-1永久；-2key不存在/已过期
     */
    long ttl(String key);


    // ====================== 缓存清理 ======================

    /**
     * 清空全部缓存
     */
    void clear();
}