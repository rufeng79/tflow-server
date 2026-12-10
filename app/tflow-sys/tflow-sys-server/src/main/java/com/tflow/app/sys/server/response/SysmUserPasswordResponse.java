package com.tflow.app.sys.server.response;

import lombok.Data;

/**
 * 重置密码结果 —— docs/API.md §16.3.7。
 *
 * <p>回传用户标识与新密码明文，供前端一次性展示；
 * 同时仍然通过邮件下发给用户本人。
 */
@Data
public class SysmUserPasswordResponse {

    /**
     * 用户主键
     */
    private Long id;

    /**
     * 用户名
     */
    private String username;

    /**
     * 重置后的密码明文 —— 仅在本次响应里返回一次
     */
    private String password;
}
