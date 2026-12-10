package com.tflow.app.sys.server.support;

import com.tflow.app.sys.server.entity.SysmTenant;
import com.tflow.app.sys.server.mapper.SysmTenantMapper;
import com.tflow.function.cache.api.ICache;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * 商户状态缓存 —— 各资源服务器判定「这家商户还能不能进来」的唯一数据源。
 *
 * <p><b>键结构：</b>
 * <pre>
 * key   = sys-server:tenant-status:{tenantId}
 * value = 商户状态（1 正常 / 0 禁用 / -1 注销）；空串表示库里状态为空
 * </pre>
 *
 * <p><b>读：</b>先看 {@link ICache}，未命中回表 {@code sys_tenant} 再写回
 * （TTL 30 分钟）。所以 Redis 被清空也能自愈，不会出现「黑名单丢了就全放行」。
 *
 * <p><b>写：</b>商户状态变更后由 {@code SysmTenantServiceImpl} 在事务提交后调用
 * {@link #sync(Long, Integer)} —— 禁用 / 注销立刻生效，不用等 TTL。
 *
 * <p><b>商户不存在按注销处理：</b>删除商户时库里已经没有这行，
 * 但对方手里的令牌可能还没过期，必须继续拦。
 *
 * <p><b>为什么不在各资源服务器自己查库：</b>每个请求都要判定，
 * 十几张业务表之外再加一次往返不值得；而且状态是「一变就该立刻生效」的东西，
 * 收口在 sys-server 写、其它服务读同一份缓存，语义只有一处。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SysmTenantStatusCache {

    /** 缓存 key 前缀，后面拼商户 id */
    private static final String KEY_PREFIX = "sys-server:tenant-status:";

    /** 正常状态 —— 只有它是「放行」的 */
    private static final int STATUS_NORMAL = 1;

    /** 库里的状态为空时缓存成空串，用来区分「没查到（key 不存在）」和「查到了但没有状态」 */
    private static final String NULL_STATUS = "";

    /** TTL 只用于兜住「有人直接改库」的场景，状态变更走 {@link #sync} 立即覆盖 */
    private static final long CACHE_TTL_MINUTES = 30;

    private final ICache cache;
    private final SysmTenantMapper tenantMapper;

    /**
     * 这个商户是否已被禁用 / 注销 / 删除
     *
     * @param tenantId 商户 id，{@code null} 按「不在黑名单」处理
     */
    public boolean isBlocked(Long tenantId) {
        if (tenantId == null) {
            return false;
        }
        Integer status = status(tenantId);
        return status != null && status != STATUS_NORMAL;
    }

    /**
     * 商户状态变更后同步缓存
     *
     * @param tenantId 商户 id
     * @param status   新状态；{@code null} 表示库里写的是空值（导入时空单元格）
     */
    public void sync(Long tenantId, Integer status) {
        if (tenantId == null) {
            return;
        }
        cache.setEx(key(tenantId), status == null ? NULL_STATUS : String.valueOf(status),
                CACHE_TTL_MINUTES, TimeUnit.MINUTES);
        log.debug("商户状态已同步到缓存：tenantId={}, status={}", tenantId, status);
    }

    /**
     * 读商户状态：先缓存后回表；商户不存在返回 {@code -1}（按注销处理）
     */
    private Integer status(Long tenantId) {
        String key = key(tenantId);
        String cached = cache.get(key);
        if (cached != null) {
            return cached.isEmpty() ? null : Integer.valueOf(cached);
        }

        SysmTenant tenant = tenantMapper.selectById(tenantId);
        Integer status = tenant == null ? -1 : tenant.getStatus();
        cache.setEx(key, status == null ? NULL_STATUS : String.valueOf(status),
                CACHE_TTL_MINUTES, TimeUnit.MINUTES);
        return status;
    }

    private static String key(Long tenantId) {
        return KEY_PREFIX + tenantId;
    }
}
