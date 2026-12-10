package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.List;

/**
 * 某个流程定义的授权名单
 *
 * <p>两组都为空 = 不限制，任何有发起权限的人都能发起。
 */
@Data
public class FlowAuthResponse {

    private Long flowDefinitionId;

    /** 已授权的岗位 */
    private List<FlowAuthSubject> posts;

    /** 已授权的用户 */
    private List<FlowAuthSubject> users;
}
