package com.tflow.app.sys.server.dto;

import lombok.Data;

import java.util.List;

/**
 * 批量保存角色权限 —— docs/API.md §16.9.4。
 *
 * <p><b>覆盖式（幂等）语义：</b>{@code permIds} 就是保存后该角色应拥有的权限全集，
 * 服务端按它全量同步 —— 多余的绑定删除、缺失的绑定新增；
 * 传空数组表示清空该角色的全部权限。
 */
@Data
public class SysmRolePermBatchSaveRequest {

    /**
     * 角色 id，必须存在
     */
    private Long roleId;

    /**
     * 保存后该角色应拥有的权限 id 全集（空数组 = 清空）
     */
    private List<Long> permIds;
}
