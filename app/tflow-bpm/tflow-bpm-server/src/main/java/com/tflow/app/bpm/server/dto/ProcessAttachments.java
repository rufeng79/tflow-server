package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 流程实例附件列表的返回结构。
 *
 * <p>抬头与节点轨迹（{@link ProcessNodeTrace}）保持一致，附件按
 * 「发起 → 各审批节点」的推进顺序平铺，前端按 {@code category} 或
 * {@code nodeId} 分组即可。
 */
@Data
public class ProcessAttachments {

    /** 流程实例 id，带 {@code PROC-} 前缀 */
    private String processInstanceId;

    /** 流程名称（{@code bpm_flow_definition.name}） */
    private String processName;

    /** 发起时使用的版本号 */
    private Integer processVersion;

    /** 发起人用户 id */
    private Long startBy;

    /** 发起人登录名 */
    private String startByName;

    /**
     * 附件列表：发起附件在前，审批附件按节点先后排列
     *
     * <p>字段名沿用前端约定的 {@code attachementData}。
     */
    private List<ProcessAttachmentData> attachementData = new ArrayList<>();
}
