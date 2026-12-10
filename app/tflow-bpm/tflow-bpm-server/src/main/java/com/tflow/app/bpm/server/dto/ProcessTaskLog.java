package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.Date;

/**
 * 流转日志（§13.13 {@code logs} 的元素）。
 *
 * <p>记录转办 / 代办 / 代办完成 / 驳回 / 拒绝 / 撤销 —— 这些动作不产生新任务，
 * 光看 {@code nodeData} 是看不到的。
 */
@Data
public class ProcessTaskLog {

    /** 动作 code：transfer / delegate / delegate_finish / return / reject / cancel */
    private String action;

    /** 动作展示名：转办 / 代办 / 代办完成 / 驳回 / 拒绝 / 撤销 */
    private String actionName;

    /** 发生动作的节点名称；流程级撤销为空 */
    private String taskName;

    /** 操作人登录名 */
    private String fromUser;

    /** 接收人登录名（转办 / 代办时有值） */
    private String toUser;

    /** 驳回目标节点名称（仅 return） */
    private String targetNodeName;

    /** 意见 / 说明 */
    private String comment;

    /** 操作时间 */
    private Date createTime;
}
