package com.tflow.app.sys.server.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.tflow.app.sys.server.dto.RolePermRelation;
import com.tflow.app.sys.server.dto.UserRoleRelation;
import com.tflow.app.sys.server.entity.SysmUserPermissionSnapshot;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

/**
 * 用户权限快照 Mapper。
 *
 * <p>全部方法显式带 {@code tenantId} 并关掉租户拦截器：刷新发生在「某个租户的
 * 管理操作」里、以及批量重建里，前者有上下文后者没有，统一成显式传参最稳，
 * 也省得 JOIN 出来的多张表被各自追加一遍 tenant_id。
 */
@Mapper
public interface SysmUserPermissionSnapshotMapper extends BaseMapper<SysmUserPermissionSnapshot> {

    /**
     * 某个用户的快照行；没有授权关系时返回 {@code null}
     */
    @InterceptorIgnore(tenantLine = "true")
    SysmUserPermissionSnapshot selectByUser(@Param("tenantId") Long tenantId, @Param("userId") Long userId);

    /**
     * 整批覆盖写（唯一键 {@code user_id}）：有则更新两个数组，无则插入
     */
    @InterceptorIgnore(tenantLine = "true")
    int upsertBatch(@Param("rows") List<SysmUserPermissionSnapshot> rows);

    @InterceptorIgnore(tenantLine = "true")
    int deleteByUser(@Param("tenantId") Long tenantId, @Param("userId") Long userId);

    @InterceptorIgnore(tenantLine = "true")
    int deleteByTenant(@Param("tenantId") Long tenantId);

    /**
     * 在职岗位带来的角色：用户 → 在职岗位 → 岗位角色
     */
    @InterceptorIgnore(tenantLine = "true")
    List<UserRoleRelation> selectPostRoles(@Param("tenantId") Long tenantId,
                                           @Param("userIds") Collection<Long> userIds);

    /**
     * 直授的额外角色（未过期）
     */
    @InterceptorIgnore(tenantLine = "true")
    List<UserRoleRelation> selectExtraRoles(@Param("tenantId") Long tenantId,
                                            @Param("userIds") Collection<Long> userIds);

    /**
     * 角色 → 权限
     */
    @InterceptorIgnore(tenantLine = "true")
    List<RolePermRelation> selectRolePerms(@Param("tenantId") Long tenantId,
                                           @Param("roleIds") Collection<Long> roleIds);

    /**
     * 持有这些角色的用户（岗位链路 + 直授链路并集）—— 角色权限变更后要刷新的对象
     */
    @InterceptorIgnore(tenantLine = "true")
    List<Long> selectUserIdsByRoles(@Param("tenantId") Long tenantId,
                                    @Param("roleIds") Collection<Long> roleIds);

    /**
     * 在职于这些岗位的用户 —— 岗位角色变更后要刷新的对象
     */
    @InterceptorIgnore(tenantLine = "true")
    List<Long> selectUserIdsByPosts(@Param("tenantId") Long tenantId,
                                    @Param("postIds") Collection<Long> postIds);

    /**
     * 租户下全部用户 id —— 全量重建用
     */
    @InterceptorIgnore(tenantLine = "true")
    List<Long> selectAllUserIds(@Param("tenantId") Long tenantId);
}
