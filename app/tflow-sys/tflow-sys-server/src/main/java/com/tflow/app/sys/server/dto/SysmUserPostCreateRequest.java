package com.tflow.app.sys.server.dto;

import lombok.Data;

import java.util.Date;

/**
 * 给用户分配岗位 —— docs/API.md §16.6.2。
 */
@Data
public class SysmUserPostCreateRequest {

    private Long userId;

    private Long postId;

    /**
     * 任职开始时间，默认当前时间
     */
    private Date startAt;

    /**
     * 离任时间，null / 省略表示在职
     */
    private Date endAt;

    /**
     * 1 在职 / 0 离任，默认 1
     */
    private Integer status;

    /**
     * 是否设为默认岗位（后台口径，不决定用户当前登录用哪个岗位）
     *
     * <p>{@code true} 时会把该用户其它任职记录的默认标记清掉；
     * 不传则保持原样 —— 用户还没有默认岗位时由服务端自动补一个。
     */
    private Boolean isDefault;
}
