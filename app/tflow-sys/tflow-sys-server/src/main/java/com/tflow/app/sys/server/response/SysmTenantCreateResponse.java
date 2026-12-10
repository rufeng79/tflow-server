package com.tflow.app.sys.server.response;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 创建商户的结果 —— 在商户信息之上一次性带回自动创建的管理员账号与初始密码。
 *
 * <p>只用于 {@code POST /api/sys-server/tenant}；列表 / 详情接口仍返回
 * {@link SysmTenantResponse}，不会带出密码。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysmTenantCreateResponse extends SysmTenantResponse {

    /**
     * 自动创建的管理员用户名（固定为 admin）
     */
    private String adminUsername;

    /**
     * 管理员初始密码明文 —— 仅在本次创建响应里返回一次
     */
    private String adminPassword;
}
