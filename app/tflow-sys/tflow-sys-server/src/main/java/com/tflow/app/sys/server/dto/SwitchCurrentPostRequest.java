package com.tflow.app.sys.server.dto;

import lombok.Data;

/**
 * 当前用户切换登录岗位 —— {@code PUT /api/sys-server/currentUser/current-post}。
 *
 * <p>切换只改 {@code user_post.is_current}：下次签发的 token 里
 * 部门 / 公司 / 子公司 / 岗位角色都会跟着变成新岗位的。
 * 默认岗位（{@code is_default}）不受影响，它只在「分配岗位」里维护。
 */
@Data
public class SwitchCurrentPostRequest {

    /**
     * 目标岗位 id（{@code post.id}，不是任职记录 id）
     */
    private Long postId;
}
