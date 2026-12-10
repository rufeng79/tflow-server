package com.tflow.app.sys.server.service.impl;

import com.tflow.app.sys.server.dto.RolePermRelation;
import com.tflow.app.sys.server.dto.UserRoleRelation;
import com.tflow.app.sys.server.entity.SysmUserPermissionSnapshot;
import com.tflow.app.sys.server.mapper.SysmUserPermissionSnapshotMapper;
import com.tflow.function.common.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

import java.util.Date;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 快照重建口径：角色 = 在职岗位 ∪ 未过期直授；权限 = 角色权限并集；
 * 一行一用户，两个 JSON 数组。
 */
class SysUserPermissionSnapshotServiceImplTest {

    private static final Long TENANT = 10L;

    private static final Long USER = 1L;

    private final SysmUserPermissionSnapshotMapper mapper = mock(SysmUserPermissionSnapshotMapper.class);

    private final SysUserPermissionSnapshotServiceImpl service =
            new SysUserPermissionSnapshotServiceImpl(mapper, JsonMapper.builder().build());

    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    @SuppressWarnings("unchecked")
    void 重建写入一行_角色与权限各一个数组_到期时间取最早() {
        TenantContextHolder.setTenantId(TENANT);
        Date later = new Date(System.currentTimeMillis() + 86_400_000L);
        Date sooner = new Date(System.currentTimeMillis() + 3_600_000L);
        when(mapper.selectPostRoles(TENANT, List.of(USER)))
                .thenReturn(List.of(relation(100L, null)));
        when(mapper.selectExtraRoles(TENANT, List.of(USER)))
                .thenReturn(List.of(relation(200L, later), relation(300L, sooner)));
        when(mapper.selectRolePerms(TENANT, Set.of(100L, 200L, 300L)))
                .thenReturn(List.of(perm(100L, 1000L), perm(200L, 2000L), perm(300L, 2000L)));

        service.refreshUser(USER);

        ArgumentCaptor<List<SysmUserPermissionSnapshot>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).upsertBatch(captor.capture());
        List<SysmUserPermissionSnapshot> rows = captor.getValue();

        assertEquals(1, rows.size());
        SysmUserPermissionSnapshot row = rows.get(0);
        assertEquals(TENANT, row.getTenantId());
        assertEquals(USER, row.getUserId());
        assertEquals("[100,200,300]", row.getRoleIds());
        // 权限去重：300 与 200 都带 2000
        assertEquals("[1000,2000]", row.getPermIds());
        assertEquals(sooner, row.getExpireAt(), "记最早到期的那个角色，读侧才能及时重建");
    }

    @Test
    @SuppressWarnings("unchecked")
    void 岗位角色不参与过期时间计算() {
        TenantContextHolder.setTenantId(TENANT);
        when(mapper.selectPostRoles(TENANT, List.of(USER))).thenReturn(List.of(relation(100L, null)));
        when(mapper.selectExtraRoles(TENANT, List.of(USER))).thenReturn(List.of());
        when(mapper.selectRolePerms(any(), anyList())).thenReturn(List.of());

        service.refreshUser(USER);

        ArgumentCaptor<List<SysmUserPermissionSnapshot>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).upsertBatch(captor.capture());
        assertNull(captor.getValue().get(0).getExpireAt());
        assertEquals("[]", captor.getValue().get(0).getPermIds());
    }

    @Test
    @SuppressWarnings("unchecked")
    void 没有授权时写空数组而不是删行() {
        TenantContextHolder.setTenantId(TENANT);
        when(mapper.selectPostRoles(TENANT, List.of(USER))).thenReturn(List.of());
        when(mapper.selectExtraRoles(TENANT, List.of(USER))).thenReturn(List.of());

        service.refreshUser(USER);

        ArgumentCaptor<List<SysmUserPermissionSnapshot>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).upsertBatch(captor.capture());
        assertEquals(1, captor.getValue().size());
        assertEquals("[]", captor.getValue().get(0).getRoleIds());
        assertEquals("[]", captor.getValue().get(0).getPermIds());
        verify(mapper, never()).deleteByUser(any(), any());
    }

    @Test
    void 没有租户上下文时不写库() {
        TenantContextHolder.clear();

        service.refreshUser(USER);

        verify(mapper, never()).upsertBatch(anyList());
    }

    @Test
    @SuppressWarnings("unchecked")
    void 角色的权限变更时刷新持有者() {
        TenantContextHolder.setTenantId(TENANT);
        when(mapper.selectUserIdsByRoles(TENANT, List.of(100L))).thenReturn(List.of(1L, 2L));
        when(mapper.selectPostRoles(any(), anyList())).thenReturn(List.of());
        when(mapper.selectExtraRoles(any(), anyList())).thenReturn(List.of());

        service.refreshUsersOfRole(100L);

        ArgumentCaptor<List<SysmUserPermissionSnapshot>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).upsertBatch(captor.capture());
        assertEquals(List.of(1L, 2L), captor.getValue().stream().map(SysmUserPermissionSnapshot::getUserId).toList());
    }

    @Test
    void 按用户读快照并解析两个数组() {
        TenantContextHolder.setTenantId(TENANT);
        when(mapper.selectByUser(TENANT, USER)).thenReturn(snapshot("[100,200]", "[1000,2000]", null));

        assertEquals(Set.of(100L, 200L), service.getRoleIds(USER));
        assertEquals(Set.of(1000L, 2000L), service.getPermIds(USER));
        assertTrue(service.hasRole(USER, 100L));
    }

    @Test
    void 快照已过期时先重建再读() {
        TenantContextHolder.setTenantId(TENANT);
        Date expired = new Date(System.currentTimeMillis() - 60_000L);
        when(mapper.selectByUser(TENANT, USER))
                .thenReturn(snapshot("[100]", "[]", expired))
                .thenReturn(snapshot("[100]", "[1000]", null));
        when(mapper.selectPostRoles(TENANT, List.of(USER))).thenReturn(List.of(relation(100L, null)));
        when(mapper.selectExtraRoles(TENANT, List.of(USER))).thenReturn(List.of());
        when(mapper.selectRolePerms(any(), anyList())).thenReturn(List.of(perm(100L, 1000L)));

        assertEquals(Set.of(1000L), service.getPermIds(USER));

        // 读到旧行 → 重建一次 → 再读一次
        verify(mapper, times(2)).selectByUser(TENANT, USER);
        verify(mapper).upsertBatch(anyList());
    }

    private static SysmUserPermissionSnapshot snapshot(String roleIds, String permIds, Date expireAt) {
        SysmUserPermissionSnapshot row = new SysmUserPermissionSnapshot();
        row.setTenantId(TENANT);
        row.setUserId(USER);
        row.setRoleIds(roleIds);
        row.setPermIds(permIds);
        row.setExpireAt(expireAt);
        return row;
    }

    private static UserRoleRelation relation(Long roleId, Date expireAt) {
        UserRoleRelation relation = new UserRoleRelation();
        relation.setUserId(USER);
        relation.setRoleId(roleId);
        relation.setExpireAt(expireAt);
        return relation;
    }

    private static RolePermRelation perm(Long roleId, Long permId) {
        RolePermRelation relation = new RolePermRelation();
        relation.setRoleId(roleId);
        relation.setPermId(permId);
        return relation;
    }
}
