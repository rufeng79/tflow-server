package com.tflow.function.common.context;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * tenant code 懒加载 —— 缓存优先、按 id 解析、回填后不重复查、无上下文时安全返回。
 */
class TenantContextHolderTest {

    @AfterEach
    void clear() {
        TenantContextHolder.clear();
        TenantContextHolder.setTenantCodeLoader(null);
    }

    @Test
    @DisplayName("缓存里有值直接返回，不触发 loader")
    void returnsCachedCodeWithoutLoader() {
        TenantContextHolder.setTenantCode("cached");
        AtomicInteger calls = new AtomicInteger();
        TenantContextHolder.setTenantCodeLoader(id -> {
            calls.incrementAndGet();
            return "resolved";
        });

        assertEquals("cached", TenantContextHolder.getTenantCode());
        assertEquals(0, calls.get());
    }

    @Test
    @DisplayName("缓存未命中时按当前 tenant id 解析并回填，同一请求只查一次")
    void lazilyResolvesAndCaches() {
        TenantContextHolder.setTenantId(7L);
        AtomicInteger calls = new AtomicInteger();
        TenantContextHolder.setTenantCodeLoader(id -> {
            assertEquals(7L, id);
            calls.incrementAndGet();
            return "seven";
        });

        assertEquals("seven", TenantContextHolder.getTenantCode());
        assertEquals("seven", TenantContextHolder.getTenantCode());
        assertEquals(1, calls.get(), "回填后不该重复查");
    }

    @Test
    @DisplayName("没注册 loader 返回 null，不抛异常")
    void returnsNullWithoutLoader() {
        TenantContextHolder.setTenantId(7L);

        assertNull(TenantContextHolder.getTenantCode());
    }

    @Test
    @DisplayName("没有 tenant id 时不调 loader，返回 null")
    void returnsNullWithoutTenantId() {
        AtomicInteger calls = new AtomicInteger();
        TenantContextHolder.setTenantCodeLoader(id -> {
            calls.incrementAndGet();
            return "x";
        });

        assertNull(TenantContextHolder.getTenantCode());
        assertEquals(0, calls.get());
    }

    @Test
    @DisplayName("loader 查不到（null / 空白）时不缓存，返回 null")
    void doesNotCacheMissingCode() {
        TenantContextHolder.setTenantId(7L);
        AtomicInteger calls = new AtomicInteger();
        TenantContextHolder.setTenantCodeLoader(id -> {
            calls.incrementAndGet();
            return id == 7L ? null : "later";
        });

        assertNull(TenantContextHolder.getTenantCode());
        assertNull(TenantContextHolder.getTenantCode());
        assertEquals(2, calls.get(), "空值不缓存，下次仍尝试解析");
    }

    @Test
    @DisplayName("clear 会清掉懒加载回填的 code，下一个请求重新解析")
    void clearDropsCachedCode() {
        TenantContextHolder.setTenantId(7L);
        AtomicInteger calls = new AtomicInteger();
        TenantContextHolder.setTenantCodeLoader(id -> {
            calls.incrementAndGet();
            return "seven";
        });

        assertEquals("seven", TenantContextHolder.getTenantCode());
        TenantContextHolder.clear();
        TenantContextHolder.setTenantId(7L);
        assertEquals("seven", TenantContextHolder.getTenantCode());
        assertEquals(2, calls.get());
    }
}
