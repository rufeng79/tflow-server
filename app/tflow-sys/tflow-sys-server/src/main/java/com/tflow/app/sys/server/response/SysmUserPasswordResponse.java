package com.tflow.app.sys.server.response;

import lombok.Data;

/**
 * 重置密码结果 —— docs/API.md §16.3.7。
 *
 * <p>只回传用户标识，<b>不回传密码明文</b>：密码通过邮件下发给用户本人
 * （文档里 mock 回传明文只是为了联调方便，真实后端不需要）。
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
}
