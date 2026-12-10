package com.tflow.app.mfa.server.store;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * enroll 阶段发出的验证码暂存（enroll send → confirm 校验之间有效）。
 *
 * <p>实现：进程内 {@link ConcurrentHashMap} + 后台清理线程。后续可替换为 Redis 实现而不动接口。
 *
 * <p>Key 格式：{@code enroll:<factorId>}。
 */
// TODO abel 这个要替换为用 cache 来存
@Slf4j
@Component
public class EnrollmentCodeStore {

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    private final long defaultTtlSeconds;

    public EnrollmentCodeStore(@Value("${mfa.enroll.code-ttl-seconds:300}") long defaultTtlSeconds) {
        this.defaultTtlSeconds = defaultTtlSeconds;
    }

    /**
     * 存验证码。factorId 即新建 mfa_factor 后获得的 id。
     */
    public void put(Long factorId, String hashedCode) {
        entries.put(key(factorId),
                new Entry(hashedCode, Instant.now().plusSeconds(defaultTtlSeconds)));
    }

    /**
     * 取验证码（不删除，供 confirm 校验）。
     */
    public String peek(Long factorId) {
        Entry e = entries.get(key(factorId));
        if (e == null || e.expiresAt.isBefore(Instant.now())) {
            return null;
        }
        return e.hashedCode;
    }

    /**
     * 取验证码并删除（一次性的 confirm 校验）。
     */
    public String take(Long factorId) {
        Entry removed = entries.remove(key(factorId));
        if (removed == null || removed.expiresAt.isBefore(Instant.now())) {
            return null;
        }
        return removed.hashedCode;
    }

    /**
     * 每分钟扫描一次清理过期条目，防止内存泄漏。
     */
    @Scheduled(fixedDelay = 60_000)
    public void purgeExpired() {
        Instant now = Instant.now();
        int before = entries.size();
        entries.entrySet().removeIf(e -> e.getValue().expiresAt.isBefore(now));
        int after = entries.size();
        if (before != after) {
            log.debug("[MFA] EnrollmentCodeStore purged {} expired entries ({} -> {})",
                    before - after, before, after);
        }
    }

    private static String key(Long factorId) {
        return "enroll:" + factorId;
    }

    private record Entry(String hashedCode, Instant expiresAt) { }
}