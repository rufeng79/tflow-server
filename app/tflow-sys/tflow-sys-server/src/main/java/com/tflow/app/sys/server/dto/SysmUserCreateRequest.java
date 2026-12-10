package com.tflow.app.sys.server.dto;

import lombok.Data;

/**
 * 创建用户 —— docs/API.md §16.3.4。
 */
@Data
public class SysmUserCreateRequest {

    private String username;

    /**
     * 姓名
     */
    private String displayName;

    private String email;

    /**
     * 已废弃：部门由「当前登录岗位」决定，建用户时不再接收部门。
     *
     * <p>字段保留只为兼容旧版前端（传了也会被忽略），分配岗位后才有部门。
     */
    @Deprecated
    private Long deptId;

    /**
     * 直属上级的用户 id，必须存在
     */
    private Long leaderId;

    /**
     * 1 启用 / 0 禁用，默认 1
     */
    private Integer status;
}
