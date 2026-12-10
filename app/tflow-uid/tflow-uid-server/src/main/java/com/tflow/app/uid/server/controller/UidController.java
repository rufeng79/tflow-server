package com.tflow.app.uid.server.controller;

import com.baomidou.mybatisplus.core.incrementer.DefaultIdentifierGenerator;
import com.baomidou.mybatisplus.core.toolkit.Sequence;
import com.tflow.app.uid.api.feign.UidFeignClient;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.TimeUnit;

@Slf4j
@RestController
@RequestMapping("/internal/uid")
public class UidController implements UidFeignClient {

    /** 雪花算法 workerId / dataCenterId 各占 5 位，上限 31，与 {@link Sequence} 的校验保持一致。 */
    private static final long MAX_ID = 31L;

    /** 推进计数器用的全局锁：同一时刻只允许一个实例分配 id。 */
    private static final String ALLOCATE_LOCK_KEY = "uid-server:allocate-lock";

    private static final String DATA_CENTER_ID_KEY = "uid-server:data-center-id";

    private static final String WORKER_ID_KEY = "uid-server:worker-id";

    /** 实例独占锁前缀，key 由 dataCenterId + workerId 组成，拿到后永不释放。 */
    private static final String INSTANCE_LOCK_PREFIX = "uid-server:instance:";

    private static final long LOCK_WAIT_SECONDS = 10L;

    /** (dataCenterId, workerId) 的全部组合数；锁冲突时重新申请，最多尝试这么多次。 */
    private static final int MAX_ALLOCATE_ATTEMPTS = (int) (MAX_ID * MAX_ID);

    private static volatile DefaultIdentifierGenerator identifierGenerator = new DefaultIdentifierGenerator(1, 1);

    private final RedissonClient redissonClient;

    public UidController(RedissonClient redissonClient) {
        this.redissonClient = redissonClient;
    }

    /**
     * 启动时分配 (dataCenterId, workerId) 并独占：
     * <ol>
     *     <li>加分配锁 -> workerId + 1；超过上限则 workerId 回到 1、dataCenterId + 1；
     *         dataCenterId 也超过上限则两者都回到 1 -> 释放分配锁。</li>
     *     <li>以 (dataCenterId, workerId) 为 key 请求实例锁；锁冲突说明这组 id 已被别的存活实例占用，
     *         重新申请 worker id 再试；拿到后构造 {@link Sequence} 设置给 {@link DefaultIdentifierGenerator}。
     *         这把锁故意不释放（Redisson 看门狗续期至进程结束），保证同一组 id 永远只有一个进程在用。</li>
     * </ol>
     * 除实例锁冲突外的任何异常都直接退出 JVM，避免退化成重复 id。
     */
    @PostConstruct
    public void initIdentifierGenerator() {
        for (int attempt = 1; attempt <= MAX_ALLOCATE_ATTEMPTS; attempt++) {
            long[] ids;
            try {
                ids = allocateIds();
            } catch (Exception e) {
                log.error("分配 uid worker id 失败，退出程序", e);
                System.exit(1);
                return;
            }

            long dataCenterId = ids[0];
            long workerId = ids[1];
            String instanceLockKey = INSTANCE_LOCK_PREFIX + dataCenterId + ":" + workerId;
            RLock instanceLock = redissonClient.getLock(instanceLockKey);
            try {
                // leaseTime = -1：交给 Redisson 看门狗续期，锁一直持有到进程结束
                if (!instanceLock.tryLock(LOCK_WAIT_SECONDS, -1, TimeUnit.SECONDS)) {
                    log.warn("uid 实例锁已被占用，重新申请 worker id: dataCenterId={}, workerId={}, attempt={}/{}",
                            dataCenterId, workerId, attempt, MAX_ALLOCATE_ATTEMPTS);
                    continue;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.error("等待 uid 实例锁被中断，退出程序: dataCenterId={}, workerId={}", dataCenterId, workerId, e);
                System.exit(1);
                return;
            } catch (Exception e) {
                log.error("获取 uid 实例锁失败，退出程序: dataCenterId={}, workerId={}, lock={}", dataCenterId, workerId, instanceLockKey, e);
                System.exit(1);
                return;
            }

            // 锁已拿到，不再释放；后续任何异常都退出 JVM，避免带着重复 id 继续跑
            try {
                identifierGenerator = new DefaultIdentifierGenerator(new Sequence(workerId, dataCenterId));
                log.info("uid 生成器初始化完成: dataCenterId={}, workerId={}, lock={}, attempt={}",
                        dataCenterId, workerId, instanceLockKey, attempt);
            } catch (Throwable t) {
                log.error("初始化 uid Sequence 失败，退出程序: dataCenterId={}, workerId={}", dataCenterId, workerId, t);
                System.exit(1);
            }
            return;
        }

        // 全部组合都被占用（实例数超过 31*31），没有可用 id
        log.error("所有 (dataCenterId, workerId) 组合均被占用，无法初始化 uid 生成器，退出程序");
        System.exit(1);
    }

    /**
     * 在分配锁内推进 Redis 里的两个计数器。
     *
     * @return {@code [dataCenterId, workerId]}
     */
    private long[] allocateIds() throws InterruptedException {
        RLock allocateLock = redissonClient.getLock(ALLOCATE_LOCK_KEY);
        if (!allocateLock.tryLock(LOCK_WAIT_SECONDS, LOCK_WAIT_SECONDS, TimeUnit.SECONDS)) {
            throw new IllegalStateException("获取 uid 分配锁超时");
        }
        try {
            RAtomicLong dataCenterCounter = redissonClient.getAtomicLong(DATA_CENTER_ID_KEY);
            RAtomicLong workerCounter = redissonClient.getAtomicLong(WORKER_ID_KEY);

            long dataCenterId = dataCenterCounter.get();
            if (dataCenterId < 1) {
                dataCenterId = 1;
                dataCenterCounter.set(1);
            }

            long workerId = workerCounter.incrementAndGet();
            if (workerId > MAX_ID) {
                workerId = 1;
                workerCounter.set(1);
                dataCenterId = dataCenterCounter.incrementAndGet();
                if (dataCenterId > MAX_ID) {
                    dataCenterId = 1;
                    dataCenterCounter.set(1);
                }
            }
            return new long[]{dataCenterId, workerId};
        } finally {
            if (allocateLock.isHeldByCurrentThread()) {
                allocateLock.unlock();
            }
        }
    }

    @GetMapping
    public Long getUid() {
        log.info("get uid..");
        return identifierGenerator.nextId(null);
    }
}
