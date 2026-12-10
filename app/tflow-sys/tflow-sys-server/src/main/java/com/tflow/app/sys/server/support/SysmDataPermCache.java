package com.tflow.app.sys.server.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.tflow.app.sys.server.entity.SysOAuthClient;
import com.tflow.app.sys.server.entity.SysmPermission;
import com.tflow.app.sys.server.entity.SysmRolePerm;
import com.tflow.app.sys.server.mapper.SysmPermissionMapper;
import com.tflow.app.sys.server.mapper.SysmRolePermMapper;
import com.tflow.app.sys.server.service.SysOAuthClientService;
import com.tflow.function.cache.api.ICache;
import com.tflow.function.common.context.TenantContextHolder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * 「数据权限点 → 哪些角色」的缓存 —— 数据权限 Internal API 的唯一数据源。
 *
 * <p><b>为什么要缓存：</b>这条映射是全局配置（{@code permission} + {@code role_perm}），
 * 与「谁在查」无关，但每次带 {@code @DataPerm} 的查询都要用。走 Redis 之后，
 * 除了第一次回源，后续调用只是 1 次 HGET。
 *
 * <p><b>存储结构：</b>
 * <pre>
 * key   = sys-server:data-perm:{tenantId}:{clientCode}
 * 类型  = hash
 * field = 权限 code（如 user:data:list）
 * value = 角色 id 列表的 JSON（如 [1,2,3]）
 * </pre>
 * 一个租户 + 一个 client 共用一份 hash：权限是按 client 隔离的
 * （{@code permission} 唯一键 {@code (client_id, perm_code)}），所以 key 里必须带 clientCode。
 *
 * <p><b>并发回源：</b>第一次没数据时用 Redisson 分布式锁（{@code key + ":lock"}）
 * 挡住同一租户 + client 的并发请求，只让一个请求查库；没抢到锁的直接回源、
 * 不写缓存，避免把别人算出来的结果覆盖成半截。
 *
 * <p><b>失效：</b>角色授权变化（{@link #evictTenant()}）时按租户删掉所有 client 的 key；
 * 另外 hash 有 30 分钟 TTL 兜底，防止漏删导致一直用旧配置。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SysmDataPermCache {

    /**
     * 缓存 key 前缀 —— 前面带服务名，Redis 里一眼能看出是谁的数据
     */
    private static final String KEY_PREFIX = "sys-server:data-perm:";

    private static final String LOCK_SUFFIX = ":lock";

    /**
     * 兜底 TTL（分钟）—— 授权变更会主动失效，这里的 TTL 只是防漏删
     */
    private static final long CACHE_TTL_MINUTES = 30;

    /**
     * 抢锁最长等待 3 秒：等不到就自己回源，宁可多查一次库也不让请求卡住
     */
    private static final long LOCK_WAIT_SECONDS = 3;

    /**
     * 锁租期 10 秒：持锁线程挂了也能自动释放
     */
    private static final long LOCK_LEASE_SECONDS = 10;

    private final ICache cache;
    private final RedissonClient redissonClient;
    private final SysmPermissionMapper permissionMapper;
    private final SysmRolePermMapper rolePermMapper;
    private final SysOAuthClientService oauthClientService;
    private final JsonMapper jsonMapper;

    /**
     * 某个权限点被授予的角色 id
     *
     * <p>先查缓存；缓存里没有这个 field 才回源，回源前后各查一次（双重检查），
     * 保证并发场景下只有第一个请求真的查库。
     *
     * @param clientCode 调用方应用名（OAuth client_id 字符串）
     * @param permCode   权限 code
     * @return 角色 id 列表；权限点没绑角色 / client 不存在时返回空列表（空列表也会缓存，避免反复回源）
     */
    public List<Long> listRoleIds(String clientCode, String permCode) {
        if (clientCode == null || clientCode.isBlank() || permCode == null || permCode.isBlank()) {
            return List.of();
        }
        Long tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            // 没有租户上下文（不该发生：内部调用一定带租户 header）
            return List.of();
        }

        String key = key(tenantId, clientCode);
        List<Long> cached = readCache(key, permCode);
        if (cached != null) {
            return cached;
        }

        RLock lock = redissonClient.getLock(key + LOCK_SUFFIX);
        boolean locked = false;
        try {
            locked = lock.tryLock(LOCK_WAIT_SECONDS, LOCK_LEASE_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            // 中断就按「没抢到锁」处理，别把中断状态吞掉
            Thread.currentThread().interrupt();
        }

        try {
            if (locked) {
                // 双重检查：等锁期间可能已经被别的实例写好了
                List<Long> filled = readCache(key, permCode);
                if (filled != null) {
                    return filled;
                }
            }
            List<Long> roleIds = queryRoleIds(clientCode, permCode);
            if (locked) {
                writeCache(key, permCode, roleIds);
            }
            return roleIds;
        } finally {
            if (locked) {
                try {
                    if (lock.isHeldByCurrentThread()) {
                        lock.unlock();
                    }
                } catch (IllegalMonitorStateException e) {
                    // 租期到了被自动释放 —— 结果已经算出来了，不用管
                    log.debug("数据权限缓存锁租期已过，跳过解锁: key={}", key);
                }
            }
        }
    }

    /**
     * 当前租户的数据权限缓存全部失效 —— 角色授权（{@code role_perm}）变更后调用
     *
     * <p>key 里带 clientCode，所以按租户下的 client 逐个删；client 数量很少（个位数），
     * 不值得为此引入 Redis 的 SCAN。
     *
     * <p>有事务时挂到 afterCommit：提交前就删的话，并发请求会拿旧配置又把缓存填回去。
     */
    public void evictTenant() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    doEvictTenant();
                }
            });
            return;
        }
        doEvictTenant();
    }

    private void doEvictTenant() {
        Long tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            return;
        }
        for (SysOAuthClient client : oauthClientService.listAllClients()) {
            if (client != null && client.getClientId() != null) {
                cache.del(key(tenantId, client.getClientId()));
            }
        }
        log.debug("已清理租户 {} 的数据权限缓存", tenantId);
    }

    /**
     * 回源：权限 code（限定在本 client 范围内）→ 权限 id → {@code role_perm} → 角色 id
     */
    private List<Long> queryRoleIds(String clientCode, String permCode) {
        Long clientId = oauthClientService.getClientIdByClientId(clientCode);
        if (clientId == null) {
            // client 配错 / 还没建 —— 当作没有角色，调用方按「没配就不拦」处理
            log.debug("数据权限未命中：client 不存在 clientCode={}, permCode={}", clientCode, permCode);
            return List.of();
        }
        List<SysmPermission> permissions = permissionMapper.selectList(
                new LambdaQueryWrapper<SysmPermission>()
                        .select(SysmPermission::getId)
                        .eq(SysmPermission::getClientId, clientId)
                        .eq(SysmPermission::getPermCode, permCode));
        List<Long> permIds = permissions.stream()
                .map(SysmPermission::getId)
                .filter(Objects::nonNull)
                .toList();
        if (permIds.isEmpty()) {
            return List.of();
        }
        Set<Long> roleIds = new LinkedHashSet<>();
        for (SysmRolePerm relation : rolePermMapper.selectList(
                new LambdaQueryWrapper<SysmRolePerm>().in(SysmRolePerm::getPermId, permIds))) {
            if (relation.getRoleId() != null) {
                roleIds.add(relation.getRoleId());
            }
        }
        return List.copyOf(roleIds);
    }

    /**
     * 读缓存里的一个 field；没写过返回 {@code null}（和「写过但是空列表」区分开）
     */
    private List<Long> readCache(String key, String permCode) {
        String raw = cache.hGet(key, permCode);
        if (raw == null) {
            return null;
        }
        try {
            List<?> values = jsonMapper.readValue(raw, List.class);
            List<Long> roleIds = new ArrayList<>(values.size());
            for (Object value : values) {
                if (value instanceof Number number) {
                    roleIds.add(number.longValue());
                } else if (value != null) {
                    roleIds.add(Long.valueOf(value.toString()));
                }
            }
            return List.copyOf(roleIds);
        } catch (JacksonException | NumberFormatException e) {
            // 缓存内容坏了（比如别人手改了 Redis）—— 当作没命中，走回源
            log.warn("数据权限缓存解析失败，按未命中处理: key={}, field={}", key, permCode, e);
            return null;
        }
    }

    /**
     * 写一个 field，并给整个 hash 续 TTL
     */
    private void writeCache(String key, String permCode, List<Long> roleIds) {
        try {
            cache.hSet(key, permCode, jsonMapper.writeValueAsString(roleIds));
            cache.expire(key, CACHE_TTL_MINUTES, TimeUnit.MINUTES);
        } catch (JacksonException e) {
            // 序列化失败不该影响业务查询 —— 记日志，下次再写
            log.warn("数据权限缓存写入失败: key={}, field={}", key, permCode, e);
        }
    }

    private String key(Long tenantId, String clientCode) {
        return KEY_PREFIX + tenantId + ":" + clientCode;
    }
}
