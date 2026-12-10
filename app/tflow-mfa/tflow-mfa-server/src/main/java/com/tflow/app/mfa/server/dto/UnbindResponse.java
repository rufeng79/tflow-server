package com.tflow.app.mfa.server.dto;

import lombok.Data;

/**
 * 校验验证码并解绑响应（{@code API.md §14.5}）。
 */
@Data
public class UnbindResponse {

    /** 被解绑的因子类型 */
    private FactorType factorType;

    /** 被删除的因子主键（{@code Factor.id}） */
    private Long removedId;
}
