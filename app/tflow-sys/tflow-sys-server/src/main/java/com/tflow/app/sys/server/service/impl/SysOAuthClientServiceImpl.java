package com.tflow.app.sys.server.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.sys.server.dto.ClientCreateRequest;
import com.tflow.app.sys.server.dto.ClientUpdateRequest;
import com.tflow.app.sys.server.entity.SysOAuthClient;
import com.tflow.app.sys.server.entity.SysmTenant;
import com.tflow.app.sys.server.mapper.SysOAuthClientMapper;
import com.tflow.app.sys.server.mapper.SysmTenantMapper;
import com.tflow.app.sys.server.service.SysOAuthClientService;
import com.tflow.app.sys.server.support.SystemErrors;
import com.tflow.function.common.context.TenantContextHolder;
import com.tflow.function.common.support.TenantSupport;
import com.tflow.web.exception.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
public class SysOAuthClientServiceImpl extends ServiceImpl<SysOAuthClientMapper, SysOAuthClient> implements SysOAuthClientService {

    /**
     * 「OAuth client_id 字符串 → {@code sys_oauth_client.id} 主键」的本地缓存。
     *
     * <p>鉴权是高频读路径，每次校验都去查 {@code sys_oauth_client} 会多打一次 IO。
     * {@code client_id} 创建后不可改（{@link #updateClient} 不接受 clientId），
     * 所以这个映射是稳定的；新建 / 删除 client 时在对应方法里同步维护。
     */
    private final Map<String, Long> clientIdCache = new ConcurrentHashMap<>();

    /**
     * 商户表 —— 只用来校验归属、补商户名称。
     *
     * <p>{@code SysmTenantMapper} 整体 {@code @InterceptorIgnore}，不参与租户过滤，
     * 平台视角下也能查到任意商户。
     */
    private final SysmTenantMapper tenantMapper;

    @Override
    @Transactional
    public SysOAuthClient createClient(ClientCreateRequest request) {
        SysOAuthClient client = new SysOAuthClient();
        client.setTenantId(resolveTenantIdForCreate(request.getTenantId()));
        client.setClientId(request.getClientId());
        client.setClientSecret("{noop}" + request.getClientSecret());
        // 兼容旧调用：未传 scope 时默认 "openid"
        client.setScope(request.getScope() != null ? request.getScope() : "openid");
        client.setAuthorizedGrantTypes(request.getAuthorizedGrantTypes());
        client.setRedirectUri(request.getRedirectUri());
        client.setAccessTokenValidity(request.getAccessTokenValidity());
        client.setRefreshTokenValidity(request.getRefreshTokenValidity());
        client.setAdditionalInformation(request.getAdditionalInformation());
        client.setStatus(request.getStatus() != null ? request.getStatus() : 1);
        client.setIsPlatformOnly(resolveIsPlatformOnlyForCreate(request.getIsPlatformOnly()));
        baseMapper.insert(client);

        // 新 client 立即可被鉴权链路按名字查到
        clientIdCache.put(client.getClientId(), client.getId());

        // 注意：这里不再自动挂任何权限。
        // 「能访问本应用」原来靠一条合成的 client:{clientId}:access 权限表达，
        // 现在权限按 client 严格隔离（permission.client_id），
        // 该不该放行由管理员在「角色 → 权限」里按 client 作用域授权决定。

        return client;
    }

    @Override
    public Page<SysOAuthClient> listClients(String clientId, Integer status, long page, long size) {

        Page<SysOAuthClient> p = new Page<>(page, size);

        LambdaQueryWrapper<SysOAuthClient> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysOAuthClient::getTenantId, TenantContextHolder.getTenantId())
                .eq(StringUtils.hasText(clientId), SysOAuthClient::getClientId, clientId)
                .eq(status != null, SysOAuthClient::getStatus, status);

        return baseMapper.selectPage(p, wrapper);
    }

    @Override
    public Map<Long, String> loadTenantNames(Collection<Long> tenantIds) {
        if (tenantIds == null || tenantIds.isEmpty()) {
            return Map.of();
        }
        Set<Long> ids = new LinkedHashSet<>();
        for (Long id : tenantIds) {
            if (id != null) {
                ids.add(id);
            }
        }
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new HashMap<>();
        for (SysmTenant tenant : tenantMapper.selectBatchIds(ids)) {
            names.put(tenant.getId(), tenant.getTenantName());
        }
        return names;
    }

    /**
     * 新建 client 落哪个商户。
     *
     * <p>不传 / 等于当前商户 → 当前商户（原来的行为，租户自建 client 走这条）。
     * 传了别的商户 → 只有平台租户能做，且商户必须存在：
     * 写错一个 id 会得到一个谁都用不了的 client，早点拦下来。
     */
    private Long resolveTenantIdForCreate(Long requested) {
        Long currentTenantId = TenantContextHolder.getTenantId();
        if (requested == null || requested.equals(currentTenantId)) {
            return currentTenantId;
        }
        SystemErrors.require(TenantSupport.isPlatformTenant(),
                "CLIENT-403", "system.client.tenant.forbidden");
        SystemErrors.require(tenantMapper.selectById(requested) != null,
                "CLIENT-400", "system.client.tenant.notfound");
        return requested;
    }

    /**
     * 以目标商户的身份执行一次写操作。
     *
     * <p>平台视角下列表能看到别的商户的 client，但 UPDATE / DELETE 会被
     * {@code UpdateTenantLineInnerInterceptor} 自动补上 {@code tenant_id = 当前商户}，
     * 结果是「更新 0 行」而不是报错 —— 改了没生效还提示成功。
     * 这里临时把租户上下文切到那条记录所属的商户，执行完立刻还原。
     *
     * <p>{@code TenantSupport.isPlatformTenant()} 读的是 SecurityContext 里的用户租户，
     * 不受这个临时切换影响，所以权限判断放在外层做。
     */
    private <T> T writeAsTenant(SysOAuthClient client, Supplier<T> action) {
        Long currentTenantId = TenantContextHolder.getTenantId();
        if (!TenantSupport.isPlatformTenant()
                || Objects.equals(client.getTenantId(), currentTenantId)) {
            return action.get();
        }
        TenantContextHolder.setTenantId(client.getTenantId());
        try {
            return action.get();
        } finally {
            TenantContextHolder.setTenantId(currentTenantId);
        }
    }

    @Override
    public List<SysOAuthClient> listAllClients() {
        // 下拉选择用：按 client_id 升序，选项顺序稳定
        // 范围交给租户拦截器：本商户的 client + 平台公共 client（is_platform_only = 0）。
        // 不能在这里按 tenant_id 收窄 —— 「角色授权」里租户要能给自己分配
        // 平台 client（sys-server / bpm-server）的权限；只配自己 client 的「菜单管理」
        // 由前端按返回的 tenantId 过滤（pages/system/permission）。
        return baseMapper.selectList(new LambdaQueryWrapper<SysOAuthClient>()
                .orderByAsc(SysOAuthClient::getClientId));
    }

    @Override
    public List<SysOAuthClient> listSelfClients() {
        return baseMapper.selectList(new LambdaQueryWrapper<SysOAuthClient>()
                .eq(SysOAuthClient::getTenantId, TenantContextHolder.getTenantId())
                .orderByAsc(SysOAuthClient::getClientId));
    }

    @Override
    public SysOAuthClient getClientById(Long id) {
        return baseMapper.selectById(id);
    }

    @Override
    public SysOAuthClient getClientByClientId(String clientId) {
        return baseMapper.selectOne(new LambdaQueryWrapper<SysOAuthClient>()
                .eq(SysOAuthClient::getClientId, clientId));
    }

    @Override
    public Long getClientIdByClientId(String clientId) {
        if (clientId == null || clientId.isBlank()) {
            return null;
        }
        Long cached = clientIdCache.get(clientId);
        if (cached != null) {
            return cached;
        }
        List<SysOAuthClient> clients = baseMapper.selectList(new LambdaQueryWrapper<SysOAuthClient>()
                .eq(SysOAuthClient::getClientId, clientId));
        if (clients.isEmpty()) {
            // 查不到不写缓存 —— client 可能稍后才被创建，下次再查库即可
            return null;
        }
        if (clients.size() > 1) {
            // client_id 本应唯一（seed 保证，DB 上有唯一索引兜底）。
            // 真出现重复说明数据被改坏了：无从判断该用哪个 client 划权限范围，
            // 只能拒绝（fail-closed），等 DBA 修数据。
            throw new BizException("validation.client.duplicated");
        }
        Long id = clients.get(0).getId();
        clientIdCache.put(clientId, id);
        return id;
    }

    @Override
    @Transactional
    public SysOAuthClient updateClient(Long id, ClientUpdateRequest request) {
        SysOAuthClient client = getClientById(id);
        if (client == null) {
            throw new BizException("validation.client.notfound");
        }
        if (request.getClientSecret() != null) {
            client.setClientSecret("{noop}" + request.getClientSecret());
        }
        if (request.getScope() != null) {
            client.setScope(request.getScope());
        }
        if (request.getAuthorizedGrantTypes() != null) {
            client.setAuthorizedGrantTypes(request.getAuthorizedGrantTypes());
        }
        if (request.getRedirectUri() != null) {
            client.setRedirectUri(request.getRedirectUri());
        }
        if (request.getAccessTokenValidity() != null) {
            client.setAccessTokenValidity(request.getAccessTokenValidity());
        }
        if (request.getRefreshTokenValidity() != null) {
            client.setRefreshTokenValidity(request.getRefreshTokenValidity());
        }
        if (request.getAdditionalInformation() != null) {
            client.setAdditionalInformation(request.getAdditionalInformation());
        }
        if (request.getStatus() != null) {
            client.setStatus(request.getStatus());
        }
        applyIsPlatformOnly(client, request.getIsPlatformOnly());
        writeAsTenant(client, () -> baseMapper.updateById(client));
        return client;
    }

    /**
     * 新建 client 时的 {@code is_platform_only}。
     *
     * <p>平台超管想标成「仅平台可用」就标；租户管理员不行 ——
     * 租户自己的 client 本来就只在自己租户内有效，再标成平台专用自相矛盾，
     * 传了 1 直接报错，不给它静默忽略的机会。
     *
     * @param requested 请求里带的值，null 表示没传
     * @return 落库的值
     */
    private Integer resolveIsPlatformOnlyForCreate(Integer requested) {
        if (TenantSupport.isPlatformTenant()) {
            return requested == null ? 0 : requested;
        }
        SystemErrors.require(requested == null || requested == 0,
                "CLIENT-403", "system.client.platformonly.forbidden");
        return 0;
    }

    /**
     * 更新 client 时的 {@code is_platform_only} —— 只有平台租户能改。
     *
     * <p>租户管理员改不了这个字段：值一样当没改，不一样直接报错。
     *
     * @param requested 请求里带的值，null 表示没传（不改）
     */
    private void applyIsPlatformOnly(SysOAuthClient client, Integer requested) {
        if (requested == null) {
            return;
        }
        if (TenantSupport.isPlatformTenant()) {
            client.setIsPlatformOnly(requested);
            return;
        }
        SystemErrors.require(Objects.equals(requested, client.getIsPlatformOnly()),
                "CLIENT-403", "system.client.platformonly.forbidden");
    }

    @Override
    @Transactional
    public SysOAuthClient deleteClient(Long id) {
        SysOAuthClient client = getClientById(id);
        if (client == null) {
            throw new BizException("validation.client.notfound");
        }
        writeAsTenant(client, () -> baseMapper.deleteById(id));
        // client 已不存在，缓存里的映射同步失效（鉴权链路按名字查不到 client → 拒绝）
        clientIdCache.remove(client.getClientId());
        return client;
    }
}
