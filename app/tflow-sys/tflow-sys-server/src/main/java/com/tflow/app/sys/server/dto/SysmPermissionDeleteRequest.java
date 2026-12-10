package com.tflow.app.sys.server.dto;

import lombok.Data;

import java.util.List;

/**
 * 删除权限 —— docs/API.md §16.5.6。
 *
 * <p>单个 / 批量删除共用这一个请求体。请求<b>全有或全无</b>：
 * 只要有一个 id 不存在、或有权限不满足删除条件，就一条都不删。
 */
@Data
public class SysmPermissionDeleteRequest {

    /**
     * 要删除的权限 id 列表 —— 必填，不能为空
     */
    private List<Long> ids;

    /**
     * 是否级联删除这些权限的所有下级权限，默认 {@code false}
     *
     * <p>关闭时，待删权限的下级如果也在待删集合里，不算「存在下级权限」；
     * 但下级不在待删集合里就拒绝删除。
     */
    private Boolean cascade;

    /**
     * 是否解除这些权限与角色的关联关系（{@code role_perm}），默认 {@code false}
     *
     * <p>关闭时，只要待删权限被任意角色引用就拒绝删除，与 {@code cascade} 无关。
     */
    private Boolean unbindRoles;
}
