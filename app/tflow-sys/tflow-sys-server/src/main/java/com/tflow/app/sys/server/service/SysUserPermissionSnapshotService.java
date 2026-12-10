package com.tflow.app.sys.server.service;

import java.util.Collection;
import java.util.Set;

/**
 * 用户权限快照 —— 鉴权用的扁平化授权关系。
 *
 * <p><b>为什么要有它：</b>{@code SysPermissionInternalController#checkPermission} 是每个
 * {@code hasAuthority(...)} 都要调的接口。原来每次都现算「用户 → 岗位 → 角色 → 权限」，
 * 一次校验 4~5 条 JOIN 查询，而且大部分结果是稳定的。把结果物化成
 * {@code sys_user_permission_snapshot} 之后，校验退化成两次索引命中：
 * <ol>
 *   <li>权限 code → 权限 id（{@code sys_permission} 的唯一键）</li>
 *   <li>{@code user_id} 取一行，反序列化 {@code perm_ids} / {@code role_ids} 两个 JSON 数组</li>
 * </ol>
 *
 * <p><b>一行一用户：</b>两个 JSON 字段装下全部角色 id 与权限 id，
 * 不再按「用户 + 单个 id」散成几百行。角色不区分 scope。
 *
 * <p><b>写侧：</b>授权关系的每个变更点（分配 / 离任岗位、直授 / 撤销额外角色、
 * 岗位绑 / 解绑角色、角色分配 / 回收权限、删用户、删租户）都必须调
 * {@code refresh*} —— 快照是派生数据，漏刷就是权限判定错误。
 */
public interface SysUserPermissionSnapshotService {

    /**
     * 用户当前拥有的角色 id（在职岗位 + 未过期的直授角色）
     *
     * <p>快照行里的 {@code expire_at} 已过期时会先就地重建这一行再返回，
     * 保证「临时角色到期即失效」。
     */
    Set<Long> getRoleIds(Long userId);

    /**
     * 用户当前拥有的权限 id（角色带的权限并集）
     */
    Set<Long> getPermIds(Long userId);

    /**
     * 用户是否持有某角色
     */
    boolean hasRole(Long userId, Long roleId);

    /**
     * 重建单个用户的快照（授权变更后调用，事务内）
     */
    void refreshUser(Long userId);

    /**
     * 批量重建（去重、分片）
     */
    void refreshUsers(Collection<Long> userIds);

    /**
     * 角色的权限变了 —— 刷新所有持有该角色的用户
     */
    void refreshUsersOfRole(Long roleId);

    /**
     * 角色的权限批量变了 —— 刷新所有持有这些角色的用户
     */
    void refreshUsersOfRoles(Collection<Long> roleIds);

    /**
     * 岗位的角色变了 —— 刷新该岗位上的在职用户
     */
    void refreshUsersOfPost(Long postId);

    /**
     * 岗位的角色批量变了
     */
    void refreshUsersOfPosts(Collection<Long> postIds);

    /**
     * 删用户时清掉它的快照
     */
    void deleteByUser(Long userId);

    /**
     * 删租户时清掉整个租户的快照
     */
    void deleteByTenant(Long tenantId);

    /**
     * 重建当前租户的全部用户快照（修复用；幂等）
     *
     * @return 刷新的用户数
     */
    int rebuildTenant();
}
