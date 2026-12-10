package com.tflow.app.sys.server.dto;

import lombok.Data;

/**
 * 修改当前登录用户的密码 —— docs/API.md §1.13 {@code PUT /api/currentUser/password}。
 *
 * <p>明文口令只在服务内部流转：原密码由 sys-server 用 {@code PasswordEncoder} 比对，
 * 新密码哈希后落库，明文不写库、不写日志。
 */
@Data
public class CurrentUserPasswordRequest {

    /**
     * 当前密码（明文）
     */
    private String oldPassword;

    /**
     * 新密码（明文），至少 6 位，且不能与当前密码相同
     */
    private String newPassword;
}
