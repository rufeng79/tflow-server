package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * §13.13 流程实例节点轨迹（流程图 / 时间轴渲染用）
 *
 * <p>只给「走到哪、谁处理、什么时候」这几样，不带表单和变量 ——
 * 表单 / 变量走 §13.12 的 {@link ProcessInstanceDetail}。
 *
 * <p>开始节点由实例数据组装，其余节点全部读 {@code bpm_ru_task}，不查 Flowable。
 */
@Data
public class ProcessNodeTrace {

    /** 流程实例 id，带 {@code PROC-} 前缀 */
    private String processInstanceId;

    /** 流程名称（{@code bpm_flow_definition.name}） */
    private String processName;

    /** 发起时使用的版本号，如 1 */
    private Integer processVersion;

    /** 发起人用户 id */
    private Long startBy;

    /** 发起人登录名 */
    private String startByName;

    /** 节点轨迹：开始节点在前，userTask 按任务创建时间正序 */
    private List<ProcessNodeData> nodeData = new ArrayList<>();

    /** 流转日志：转办 / 代办 / 驳回 / 拒绝 / 撤销，按操作时间正序 */
    private List<ProcessTaskLog> logs = new ArrayList<>();
}
