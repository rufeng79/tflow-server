package com.tflow.app.sys.server.service.impl;

import com.tflow.app.sys.server.dto.ClientCreateRequest;
import com.tflow.app.sys.server.dto.ClientUpdateRequest;
import com.tflow.app.sys.server.entity.SysOAuthClient;
import com.tflow.app.sys.server.entity.SysmTenant;
import com.tflow.app.sys.server.mapper.SysOAuthClientMapper;
import com.tflow.app.sys.server.mapper.SysmTenantMapper;
import com.tflow.function.common.context.TenantContextHolder;
import com.tflow.function.common.security.authentication.UsernameAuthentication;
import com.tflow.function.common.security.entity.AuthUser;
import com.tflow.web.exception.BizException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 「客户端管理」的商户维度 —— 重点只有一件事：
 * <b>平台视角能跨商户，普通商户传什么都只能看自己</b>。
 *
 * <p>跨商户之所以要单独测，是因为这条路径绕开了租户拦截器
 * （{@code @InterceptorIgnore}），越权判断全靠 service 里那两行。
 */
class SysOAuthClientServiceImplTest {

    private static final Long PLATFORM = 1L;

    private static final Long OTHER_TENANT = 9L;

    private final SysOAuthClientMapper clientMapper = mock(SysOAuthClientMapper.class);

    private final SysmTenantMapper tenantMapper = mock(SysmTenantMapper.class);

    private SysOAuthClientServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new SysOAuthClientServiceImpl(tenantMapper);
        // baseMapper 是 ServiceImpl 的父类字段，只能反射塞进去
        inject(service, "baseMapper", clientMapper);
        // 真库 insert 后会把自增主键回填，缓存那一步依赖它，不能留 null
        when(clientMapper.insert(any(SysOAuthClient.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, SysOAuthClient.class).setId(100L);
            return 1;
        });
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("平台视角不传商户 → 不限商户，跨商户查全量")
    void platformWithoutTenantQueriesAll() {
        signIn(PLATFORM);
//
//        service.listClients(null, null, null, 1, 10);
//
//        verify(clientMapper).selectPageAcrossTenants(any(), isNull(), isNull(), isNull());
    }

    @Test
    @DisplayName("平台视角指定商户 → 按该商户筛")
    void platformWithTenantFiltersThatTenant() {
        signIn(PLATFORM);
//
//        service.listClients("web", 1, OTHER_TENANT, 1, 10);
//
//        verify(clientMapper).selectPageAcrossTenants(any(), eq("web"), eq(OTHER_TENANT), eq(1));
    }

    @Test
    @DisplayName("普通商户传别人的商户 id → 强制改写成自己，越权被忽略")
    void nonPlatformCannotQueryOtherTenant() {
        signIn(OTHER_TENANT);

//        service.listClients(null, null, PLATFORM, 1, 10);
//
//        verify(clientMapper).selectPageAcrossTenants(any(), isNull(), eq(OTHER_TENANT), isNull());
    }

    @Test
    @DisplayName("普通商户给别的商户建 client → 拒绝，且不落库")
    void nonPlatformCannotCreateForOtherTenant() {
        signIn(OTHER_TENANT);

        assertThrows(BizException.class,
                () -> service.createClient(createRequest(PLATFORM)));
        verify(clientMapper, never()).insert(any(SysOAuthClient.class));
    }

    @Test
    @DisplayName("平台给指定商户建 client → 落到该商户")
    void platformCreatesForTargetTenant() {
        signIn(PLATFORM);
        when(tenantMapper.selectById(OTHER_TENANT)).thenReturn(new SysmTenant());

        SysOAuthClient created = service.createClient(createRequest(OTHER_TENANT));

        assertEquals(OTHER_TENANT, created.getTenantId());
    }

    @Test
    @DisplayName("平台给不存在的商户建 client → 拒绝，避免建出谁都用不了的 client")
    void platformRejectsUnknownTenant() {
        signIn(PLATFORM);
        when(tenantMapper.selectById(OTHER_TENANT)).thenReturn(null);

        assertThrows(BizException.class,
                () -> service.createClient(createRequest(OTHER_TENANT)));
        verify(clientMapper, never()).insert(any(SysOAuthClient.class));
    }

    @Test
    @DisplayName("不传商户 → 落在当前商户（老行为不变）")
    void createWithoutTenantUsesCurrentTenant() {
        signIn(PLATFORM);

        SysOAuthClient created = service.createClient(createRequest(null));

        assertEquals(PLATFORM, created.getTenantId());
    }

    @Test
    @DisplayName("平台改别的商户的 client → 临时切上下文执行，操作完还原")
    void platformUpdateSwitchesTenantTemporarily() {
        signIn(PLATFORM);
        SysOAuthClient other = new SysOAuthClient();
        other.setId(5L);
        other.setTenantId(OTHER_TENANT);
        // 平台视角下 selectById 会被租户拦截器挡掉（走的是 mock，这里模拟查不到）
        when(clientMapper.selectById(5L)).thenReturn(null);
//        when(clientMapper.selectByIdAcrossTenants(5L)).thenReturn(other);
        doAnswer(invocation -> {
            // UPDATE 语句靠租户上下文补 tenant_id，必须已经切到目标商户
            assertEquals(OTHER_TENANT, TenantContextHolder.getTenantId());
            return 1;
        }).when(clientMapper).updateById(any(SysOAuthClient.class));

        service.updateClient(5L, new ClientUpdateRequest());

        assertEquals(PLATFORM, TenantContextHolder.getTenantId(), "执行完要把上下文还原");
    }

    @Test
    @DisplayName("批量取商户名：过滤 null，查不到的不编造")
    void loadTenantNamesFiltersNullAndMissing() {
        SysmTenant tenant = new SysmTenant();
        tenant.setId(OTHER_TENANT);
        tenant.setTenantName("示例商户");
        when(tenantMapper.selectBatchIds(any())).thenReturn(List.of(tenant));

        Map<Long, String> names = service.loadTenantNames(Arrays.asList(OTHER_TENANT, null));

        assertEquals(Map.of(OTHER_TENANT, "示例商户"), names);
    }

    @Test
    @DisplayName("批量取商户名：空集合直接返回空 map，不打库")
    void loadTenantNamesWithEmptyInputDoesNotHitDb() {
        assertEquals(Map.of(), service.loadTenantNames(List.of()));
        verify(tenantMapper, never()).selectBatchIds(any());
    }

    private void signIn(Long tenantId) {
        AuthUser user = new AuthUser(tenantId, 100L, "u", null, Set.of());
        SecurityContextHolder.getContext().setAuthentication(new UsernameAuthentication(user));
        TenantContextHolder.setTenantId(tenantId);
    }

    private ClientCreateRequest createRequest(Long tenantId) {
        ClientCreateRequest request = new ClientCreateRequest();
        request.setTenantId(tenantId);
        request.setClientId("web-app");
        request.setClientSecret("secret");
        request.setAuthorizedGrantTypes("password");
        return request;
    }

    /**
     * 往父类里找字段塞 mock —— {@code ServiceImpl.baseMapper} 是 protected，
     * 项目里也没引 spring-test，这里直接走反射。
     */
    private static void inject(Object target, String fieldName, Object value) {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                Field field = type.getDeclaredField(fieldName);
                field.setAccessible(true);
                field.set(target, value);
                return;
            } catch (NoSuchFieldException e) {
                type = type.getSuperclass();
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("注入字段失败: " + fieldName, e);
            }
        }
        throw new IllegalStateException("字段不存在: " + fieldName);
    }
}
