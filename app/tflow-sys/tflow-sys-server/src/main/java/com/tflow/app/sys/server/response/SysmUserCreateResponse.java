package com.tflow.app.sys.server.response;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 创建用户的结果 —— 在用户信息之上一次性带回服务端生成的初始密码明文。
 *
 * <p>只用于 {@code POST /api/sys-server/user}；列表 / 详情接口仍返回
 * {@link SysmUserResponse}，不会带出密码。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysmUserCreateResponse extends SysmUserResponse {

    /**
     * 初始密码明文 —— 仅在本次创建响应里返回一次
     */
    private String password;
}
