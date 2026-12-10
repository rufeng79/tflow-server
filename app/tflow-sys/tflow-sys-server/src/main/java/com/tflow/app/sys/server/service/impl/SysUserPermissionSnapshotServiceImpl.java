package com.tflow.app.sys.server.service.impl;

import com.tflow.app.sys.server.dto.RolePermRelation;
import com.tflow.app.sys.server.dto.UserRoleRelation;
import com.tflow.app.sys.server.entity.SysmUserPermissionSnapshot;
import com.tflow.app.sys.server.mapper.SysmUserPermissionSnapshotMapper;
import com.tflow.app.sys.server.service.SysUserPermissionSnapshotService;
import com.tflow.function.common.context.TenantContextHolder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * 用户权限快照实现。
 *
 * <p><b>重建口径与鉴权口径必须一致：</b>角色 = 在职岗位带来的 ∪ 未过期的直授额外角色；
 * 权限 = 这些角色在 {@code role_perm} 里的并集。之前 {@code getUserRoleIds} 的语义就是这样，
 * 这里照搬，避免快照与「现算」出现两个版本。
 *
 * <p><b>一行一用户：</b>角色 id / 权限 id 各序列化成一个 JSON 数组写进同一行。
 * 读到就是一次唯一键命中 + 两次反序列化，不再把几百行「用户-权限」关系搬来搬去。
 *
 * <p><b>覆盖而不是先删后插：</b>整批 {@code INSERT ... ON DUPLICATE KEY UPDATE}，
 * 用户失去全部授权时写空数组 {@code []}。这样任何时刻都不会出现「行被删了、还没插回来」
 * 的空窗 —— 读侧在并发期间最多读到旧值，不会读到「什么都没有」。
 *
 * <p><b>过期：</b>行上记「角色里最早的到期时间」。读到时若已过期就地重建这一行，
 * 直授的临时角色随即从数组里消失；岗位带来的同名角色不受影响。
 *
 * <p><b>事务：</b>快照写在调用方的事务里（{@code REQUIRED}）。授权变更回滚时快照一起回滚，
 * 不会出现「库里没授权、快照里有」。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysUserPermissionSnapshotServiceImpl implements SysUserPermissionSnapshotService {

    /**
     * 单次刷新的用户数 —— 一条多值 INSERT 里塞太多行会撑爆 max_allowed_packet
     */
    private static final int USER_CHUNK = 500;

    /**
     * 空数组常量：用户没有任何授权时也要落一行，读侧才不会把「没行」当成「没授权」去反复重建
     */
    private static final String EMPTY_IDS = "[]";

    private static final TypeReference<List<Long>> ID_LIST = new TypeReference<>() {
    };

    private final SysmUserPermissionSnapshotMapper snapshotMapper;

    private final JsonMapper jsonMapper;

    @Override
    public Set<Long> getRoleIds(Long userId) {
        SysmUserPermissionSnapshot row = loadRow(userId);
        return parseIds(row == null ? null : row.getRoleIds());
    }

    @Override
    public Set<Long> getPermIds(Long userId) {
        SysmUserPermissionSnapshot row = loadRow(userId);
        return parseIds(row == null ? null : row.getPermIds());
    }

    @Override
    public boolean hasRole(Long userId, Long roleId) {
        if (userId == null || roleId == null) {
            return false;
        }
        return getRoleIds(userId).contains(roleId);
    }

    @Override
    @Transactional
    public void refreshUser(Long userId) {
        if (userId == null) {
            return;
        }
        refreshUsers(List.of(userId));
    }

    @Override
    @Transactional
    public void refreshUsers(Collection<Long> userIds) {
        Long tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            log.warn("刷新用户权限快照时没有租户上下文，已跳过：{}", userIds);
            return;
        }
        List<Long> ids = userIds == null ? List.of() : userIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        for (int from = 0; from < ids.size(); from += USER_CHUNK) {
            List<Long> chunk = ids.subList(from, Math.min(from + USER_CHUNK, ids.size()));
            rebuild(tenantId, chunk);
        }
    }

    @Override
    @Transactional
    public void refreshUsersOfRole(Long roleId) {
        if (roleId == null) {
            return;
        }
        refreshUsersOfRoles(List.of(roleId));
    }

    @Override
    @Transactional
    public void refreshUsersOfRoles(Collection<Long> roleIds) {
        Long tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || roleIds == null || roleIds.isEmpty()) {
            return;
        }
        List<Long> ids = roleIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return;
        }
        refreshUsers(snapshotMapper.selectUserIdsByRoles(tenantId, ids));
    }

    @Override
    @Transactional
    public void refreshUsersOfPost(Long postId) {
        if (postId == null) {
            return;
        }
        refreshUsersOfPosts(List.of(postId));
    }

    @Override
    @Transactional
    public void refreshUsersOfPosts(Collection<Long> postIds) {
        Long tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || postIds == null || postIds.isEmpty()) {
            return;
        }
        List<Long> ids = postIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return;
        }
        refreshUsers(snapshotMapper.selectUserIdsByPosts(tenantId, ids));
    }

    @Override
    @Transactional
    public void deleteByUser(Long userId) {
        Long tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || userId == null) {
            return;
        }
        snapshotMapper.deleteByUser(tenantId, userId);
    }

    @Override
    @Transactional
    public void deleteByTenant(Long tenantId) {
        if (tenantId == null) {
            return;
        }
        snapshotMapper.deleteByTenant(tenantId);
    }

    @Override
    @Transactional
    public int rebuildTenant() {
        Long tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            return 0;
        }
        List<Long> userIds = snapshotMapper.selectAllUserIds(tenantId);
        refreshUsers(userIds);
        log.info("租户 {} 的用户权限快照已重建，共 {} 人", tenantId, userIds.size());
        return userIds.size();
    }

    /**
     * 取快照行；行上的 {@code expire_at} 已过期时先就地重建再返回。
     *
     * <p>快照是物化的，读的时候没法逐行判断「这条直授角色过期了没有」，
     * 只能靠这个时间点做一次「到期即自愈」：重建会把过期角色从数组里摘掉。
     */
    private SysmUserPermissionSnapshot loadRow(Long userId) {
        Long tenantId = TenantContextHolder.getTenantId();
        if (userId == null || tenantId == null) {
            return null;
        }
        SysmUserPermissionSnapshot row = snapshotMapper.selectByUser(tenantId, userId);
        if (row == null || row.getExpireAt() == null || row.getExpireAt().after(new Date())) {
            return row;
        }
        log.debug("用户 {} 的快照已过期（{}），就地重建", userId, row.getExpireAt());
        rebuild(tenantId, List.of(userId));
        return snapshotMapper.selectByUser(tenantId, userId);
    }

    /**
     * 重建一批用户：算出每个人的角色集合与权限并集，整批覆盖写回。
     *
     * <p>入参里的每个用户都会写一行（没有任何授权时写 {@code []}），
     * 这样「失去全部授权」也能正确表达，不依赖删除。
     */
    private void rebuild(Long tenantId, List<Long> userIds) {
        if (userIds.isEmpty()) {
            return;
        }

        // userId → roleId 集合
        Map<Long, Set<Long>> roleIdsByUser = new HashMap<>();
        // userId → 角色里最早的到期时间（岗位带来的视为永久，不参与取最小值）
        Map<Long, Date> expireByUser = new HashMap<>();
        for (UserRoleRelation relation : snapshotMapper.selectPostRoles(tenantId, userIds)) {
            if (relation.getUserId() == null || relation.getRoleId() == null) {
                continue;
            }
            roleIdsByUser.computeIfAbsent(relation.getUserId(), key -> new HashSet<>())
                    .add(relation.getRoleId());
        }
        for (UserRoleRelation relation : snapshotMapper.selectExtraRoles(tenantId, userIds)) {
            if (relation.getUserId() == null || relation.getRoleId() == null) {
                continue;
            }
            roleIdsByUser.computeIfAbsent(relation.getUserId(), key -> new HashSet<>())
                    .add(relation.getRoleId());
            if (relation.getExpireAt() != null) {
                expireByUser.merge(relation.getUserId(), relation.getExpireAt(),
                        (left, right) -> left.before(right) ? left : right);
            }
        }

        Set<Long> allRoleIds = new HashSet<>();
        roleIdsByUser.values().forEach(allRoleIds::addAll);

        Map<Long, Set<Long>> permIdsByRole = new HashMap<>();
        if (!allRoleIds.isEmpty()) {
            for (RolePermRelation relation : snapshotMapper.selectRolePerms(tenantId, allRoleIds)) {
                if (relation.getRoleId() == null || relation.getPermId() == null) {
                    continue;
                }
                permIdsByRole.computeIfAbsent(relation.getRoleId(), key -> new HashSet<>())
                        .add(relation.getPermId());
            }
        }

        List<SysmUserPermissionSnapshot> rows = new ArrayList<>(userIds.size());
        for (Long userId : userIds) {
            Set<Long> roleIds = roleIdsByUser.getOrDefault(userId, Set.of());

            Set<Long> permIds = new HashSet<>();
            for (Long roleId : roleIds) {
                permIds.addAll(permIdsByRole.getOrDefault(roleId, Set.of()));
            }

            SysmUserPermissionSnapshot row = new SysmUserPermissionSnapshot();
            row.setTenantId(tenantId);
            row.setUserId(userId);
            row.setRoleIds(toJson(roleIds));
            row.setPermIds(toJson(permIds));
            row.setExpireAt(expireByUser.get(userId));
            rows.add(row);
        }
        snapshotMapper.upsertBatch(rows);
    }

    /**
     * id 集合 → JSON 数组。用 {@link TreeSet} 排一下序，
     * 同样的授权关系每次序列化出来是同一个字符串，便于肉眼比对 / 打日志。
     */
    private String toJson(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return EMPTY_IDS;
        }
        return jsonMapper.writeValueAsString(new TreeSet<>(ids));
    }

    /**
     * JSON 数组 → id 集合；空值 / 解析失败一律按空集合处理（鉴权侧「查不到就是没有」）
     */
    private Set<Long> parseIds(String json) {
        if (json == null || json.isBlank()) {
            return Set.of();
        }
        try {
            List<Long> ids = jsonMapper.readValue(json, ID_LIST);
            return ids == null || ids.isEmpty() ? Set.of() : new LinkedHashSet<>(ids);
        } catch (JacksonException e) {
            log.warn("用户权限快照 JSON 解析失败，按空授权处理：{}", json, e);
            return Set.of();
        }
    }
}
