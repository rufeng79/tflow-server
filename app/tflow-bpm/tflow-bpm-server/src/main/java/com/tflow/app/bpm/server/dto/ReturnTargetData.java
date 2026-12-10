package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.Date;

/**
 * 驳回目标节点（§13.13 补充接口，驳回弹窗的可选项）。
 *
 * <p>只列「这个实例上已经走过、且不是当前待办」的 userTask，
 * 同一个节点走过多次只保留最近一次。
 */
@Data
public class ReturnTargetData {

    /** 节点定义 key（userTask 的 taskDefKey），驳回时回传为 targetTaskKey */
    private String taskKey;

    /** 节点名称 */
    private String taskName;

    /** 该节点最近一次的处理人登录名 */
    private String assignee;

    /** 该节点最近一次的完成时间 */
    private Date completeTime;
}
