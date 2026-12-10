package com.tflow.app.bpm.server.dto;

import lombok.Data;

/**
 * §13.7 / §13.8 操作定义元数据。
 *
 * - 设计器目录（§13.7）：系统全量支持的 Operation（如 pass / reject / return），
 *   作为节点 Setting 面板「可执行操作」多选框的可选项。
 * - 运行时任务载荷（§13.8）：userTask 节点 flowable.operations 字段展开后的子集，
 *   审批页按此渲染按钮，点击时把 code 作为 action 传给 §13.6。
 */
@Data
public class Operation {

    /** 唯一编码（如 pass / reject / return） */
    private String code;

    /** 显示名（如「通过」「拒绝」「退回」） */
    private String name;

    /** 按钮样式：primary / default / danger / dashed / link */
    private String buttonType;

    /** antd 图标名（Outlined 系列） */
    private String icon;

    /**
     * 是否系统自动附加的按钮（不是流程设计时在节点上配的）
     *
     * <p>驳回（有可退历史节点时）/ 转办 / 代办由后端按任务状态动态补上；
     * 审批页据此把它们单独放一组，用分隔线和设计器配置的按钮分开。
     * 设计器目录（13.7）里的候选项为 false。
     */
    private boolean builtin;
}