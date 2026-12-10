package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.Date;
import java.util.Map;

/**
 * §13.5 流程历史节点信息（详情接口 nodeHistories 数组元素）
 */
@Data
public class NodeHistoryItem {

    private String taskKey;
    private String taskName;
    private String formSchema;
    private Map<String, Object> variables;
    private Date completedAt;

    /**
     * 该节点处理人 —— 登录名（{@code sys_user.username}）
     *
     * <p>启动节点是流程发起人。
     */
    private String completedBy;

    private String completedByName;
}