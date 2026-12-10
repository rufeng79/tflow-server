package tflow.cache.impl;

import com.tflow.function.cache.impl.EhCacheLocalCache;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * EhCacheLocalCache 单元测试
 */
class EhCacheLocalCacheTest {

    private EhCacheLocalCache cache;

    @BeforeEach
    void setUp() {
        cache = new EhCacheLocalCache();
    }

    @AfterEach
    void tearDown() {
        if (cache != null) {
            cache.clear();
        }
    }

    // ===================================== set / setEx =====================================

    @Test
    void set_should_store_value_without_expiry() {
        cache.set("k1", "v1");
        assertEquals("v1", cache.get("k1"));
        assertTrue(cache.exists("k1"));
    }

    @Test
    void set_should_overwrite_existing_value() {
        cache.set("k1", "v1");
        cache.set("k1", "v2");
        assertEquals("v2", cache.get("k1"));
    }

    @Test
    void setEx_should_store_value_with_expiry() {
        cache.setEx("k1", "v1", 1, TimeUnit.SECONDS);
        assertEquals("v1", cache.get("k1"));
        assertTrue(cache.exists("k1"));
    }

    // ===================================== get =====================================

    @Test
    void get_should_return_null_for_nonexistent_key() {
        assertNull(cache.get("nonexistent"));
    }

    @Test
    void get_should_return_null_for_expired_key() throws Exception {
        cache.setEx("k1", "v1", 50, TimeUnit.MILLISECONDS);
        assertEquals("v1", cache.get("k1"));
        Thread.sleep(60);
        assertNull(cache.get("k1"));
    }

    @Test
    void get_should_return_stored_object() {
        cache.set("k1", 12345);
        assertEquals(12345, (Object) cache.get("k1"));

        cache.set("k2", new int[]{1, 2, 3});
        assertArrayEquals(new int[]{1, 2, 3}, (int[]) cache.get("k2"));
    }

    // ===================================== del =====================================

    @Test
    void del_should_remove_existing_key() {
        cache.set("k1", "v1");
        assertTrue(cache.exists("k1"));

        cache.del("k1");

        assertFalse(cache.exists("k1"));
        assertNull(cache.get("k1"));
    }

    @Test
    void del_should_do_nothing_for_nonexistent_key() {
        assertDoesNotThrow(() -> cache.del("nonexistent"));
    }

    // ===================================== exists =====================================

    @Test
    void exists_should_return_false_for_nonexistent_key() {
        assertFalse(cache.exists("nonexistent"));
    }

    @Test
    void exists_should_return_true_for_stored_key() {
        cache.set("k1", "v1");
        assertTrue(cache.exists("k1"));
    }

    @Test
    void exists_should_return_false_after_deletion() {
        cache.set("k1", "v1");
        cache.del("k1");
        assertFalse(cache.exists("k1"));
    }

    // ===================================== expire =====================================

    @Test
    void expire_should_update_ttl_for_existing_key() throws Exception {
        cache.set("k1", "v1");
        assertEquals(-1, cache.ttl("k1")); // 永久有效

        boolean result = cache.expire("k1", 1, TimeUnit.SECONDS);
        assertTrue(result);

        long ttl = cache.ttl("k1");
        assertTrue(ttl > 0);
        assertTrue(ttl <= 1000);
    }

    @Test
    void expire_should_return_false_for_nonexistent_key() {
        boolean result = cache.expire("nonexistent", 1, TimeUnit.SECONDS);
        assertFalse(result);
    }

    @Test
    void expire_should_extend_expiry_of_key_with_existing_ttl() throws Exception {
        cache.setEx("k1", "v1", 1, TimeUnit.SECONDS);
        Thread.sleep(500);

        cache.expire("k1", 2, TimeUnit.SECONDS);
        long ttl = cache.ttl("k1");
        assertTrue(ttl > 1500); // 剩余时间应该大于1.5秒
    }

    // ===================================== ttl =====================================

    @Test
    void ttl_should_return_minus_one_for_permanent_key() {
        cache.set("k1", "v1");
        assertEquals(-1, cache.ttl("k1"));
    }

    @Test
    void ttl_should_return_minus_two_for_nonexistent_key() {
        assertEquals(-2, cache.ttl("nonexistent"));
    }

    @Test
    void ttl_should_return_positive_value_for_key_with_ttl() throws Exception {
        cache.setEx("k1", "v1", 2, TimeUnit.SECONDS);
        long ttl = cache.ttl("k1");
        assertTrue(ttl > 0);
        assertTrue(ttl <= 2000);
    }

    @Test
    void ttl_should_return_zero_for_expired_key() throws Exception {
        cache.setEx("k1", "v1", 50, TimeUnit.MILLISECONDS);
        Thread.sleep(60);
        // Ehcache 过期后 get 返回 null，但 exists 可能仍为 true（取决于 Ehcache 回收时机）
        // ttl 对已过期 key 返回 -2
        long ttl = cache.ttl("k1");
        assertEquals(-2, ttl);
    }

    // ===================================== clear =====================================

    @Test
    void clear_should_remove_all_keys() {
        cache.set("k1", "v1");
        cache.set("k2", "v2");
        cache.set("k3", "v3");

        assertTrue(cache.exists("k1"));
        assertTrue(cache.exists("k2"));
        assertTrue(cache.exists("k3"));

        cache.clear();

        assertFalse(cache.exists("k1"));
        assertFalse(cache.exists("k2"));
        assertFalse(cache.exists("k3"));
        assertNull(cache.get("k1"));
    }

    // ===================================== CacheValueWrapper =====================================

    @Test
    void cacheValueWrapper_should_store_value_and_expireAt() {
        EhCacheLocalCache.CacheValueWrapper wrapper =
                new EhCacheLocalCache.CacheValueWrapper("val", 1234567890L);

        assertEquals("val", wrapper.getValue());
        assertEquals(1234567890L, wrapper.getExpireAtMs());

        wrapper.setExpireAtMs(9876543210L);
        assertEquals(9876543210L, wrapper.getExpireAtMs());
    }

    // ===================================== DynamicTtlExpiry =====================================

    @Test
    void dynamicTtlExpiry_getExpiryForCreation_should_return_max_duration_for_permanent() {
        EhCacheLocalCache.CacheValueWrapper wrapper =
                new EhCacheLocalCache.CacheValueWrapper("val", -1);
        EhCacheLocalCache.DynamicTtlExpiry expiry = new EhCacheLocalCache.DynamicTtlExpiry();

        var result = expiry.getExpiryForCreation("key", wrapper);

        assertEquals(java.time.Duration.ofNanos(Long.MAX_VALUE), result);
    }

    @Test
    void dynamicTtlExpiry_getExpiryForCreation_should_return_zero_for_expired() {
        EhCacheLocalCache.CacheValueWrapper wrapper =
                new EhCacheLocalCache.CacheValueWrapper("val", System.currentTimeMillis() - 1000);
        EhCacheLocalCache.DynamicTtlExpiry expiry = new EhCacheLocalCache.DynamicTtlExpiry();

        var result = expiry.getExpiryForCreation("key", wrapper);

        assertEquals(java.time.Duration.ZERO, result);
    }

    @Test
    void dynamicTtlExpiry_getExpiryForCreation_should_return_remaining_duration() {
        long futureMs = System.currentTimeMillis() + 5000;
        EhCacheLocalCache.CacheValueWrapper wrapper =
                new EhCacheLocalCache.CacheValueWrapper("val", futureMs);
        EhCacheLocalCache.DynamicTtlExpiry expiry = new EhCacheLocalCache.DynamicTtlExpiry();

        var result = expiry.getExpiryForCreation("key", wrapper);

        assertTrue(result.toMillis() > 0);
        assertTrue(result.toMillis() <= 5000);
    }

    @Test
    void dynamicTtlExpiry_getExpiryForAccess_should_return_null() {
        EhCacheLocalCache.DynamicTtlExpiry expiry = new EhCacheLocalCache.DynamicTtlExpiry();
        assertNull(expiry.getExpiryForAccess("key", () -> null));
    }

    @Test
    void dynamicTtlExpiry_getExpiryForUpdate_should_delegate_to_getExpiryForCreation() {
        EhCacheLocalCache.CacheValueWrapper wrapper =
                new EhCacheLocalCache.CacheValueWrapper("val", System.currentTimeMillis() - 1000);
        EhCacheLocalCache.DynamicTtlExpiry expiry = new EhCacheLocalCache.DynamicTtlExpiry();

        var result = expiry.getExpiryForUpdate("key", () -> wrapper, wrapper);

        assertEquals(java.time.Duration.ZERO, result);
    }

    // ===================================== hash =====================================

    @Test
    void hash_should_set_get_and_delete_fields() {
        cache.hSet("h1", "user:data:list", "[1,2,3]");
        cache.hSet("h1", "flow:data:list", "[4]");
        // 同一 field 覆盖写
        cache.hSet("h1", "flow:data:list", "[5]");

        assertEquals("[1,2,3]", cache.hGet("h1", "user:data:list"));
        assertEquals("[5]", cache.hGet("h1", "flow:data:list"));
        assertEquals(2, cache.hGetAll("h1").size());

        cache.hDel("h1", "flow:data:list");
        assertNull(cache.hGet("h1", "flow:data:list"));
        assertEquals(1, cache.hGetAll("h1").size());
    }

    @Test
    void hSet_should_keep_existing_expiry() {
        cache.setEx("h2", "ignored", 60, TimeUnit.SECONDS);
        long before = cache.ttl("h2");

        cache.hSet("h2", "field", "value");

        long after = cache.ttl("h2");
        assertTrue(after > 0, "增量写不应该把过期时间弄丢");
        assertTrue(after <= before, "过期时间不应该被延长");
    }

    @Test
    void hash_on_missing_key_should_return_empty() {
        assertNull(cache.hGet("missing", "field"));
        assertTrue(cache.hGetAll("missing").isEmpty());
        cache.hDel("missing", "field");
    }

    @Test
    void hash_should_not_conflict_with_string_value() {
        cache.set("h3", "plain");
        // 值不是 map 时按「没有这个 hash」处理，不能抛异常
        assertNull(cache.hGet("h3", "field"));
        assertTrue(cache.hGetAll("h3").isEmpty());
    }

}
