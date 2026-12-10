package com.tflow.app.bpm.server.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * §13.3 启动流程实例请求体
 *
 * 申请人 = SecurityContext 当前登录用户（不传 startBy）
 * formId 可选：BPMN 未配置启动表单时允许为 null
 */
@Data
public class StartProcessParams {

    @NotNull(message = "{validation.runtime.process.nostartparam}")
    private Long flowDefinitionId;

    @NotNull(message = "{validation.runtime.process.nostartparam}")
    private Long flowVersionId;

    /** 可选：未配置 startForm 时传 null */
    private Long formId;

    private Map<String, Object> variables;

    /**
     * 发起时上传的附件 id（{@code POST /files} 的返回值）
     *
     * <p>发起成功后绑定到实例上（{@code bpm_file.biz_type='instance'}），
     * 并写进 {@code bpm_ru_flow_instance.start_attachment_ids}。
     */
    private List<Long> attachmentIds;

    /**
     * 表单里 Upload 字段上传的附件 id（前端从表单值里收集）
     *
     * <p>与 {@link #attachmentIds}（「添加附件」传的）分开：这些是填单时传的文件，
     * <b>只绑到实例上</b>（{@code bpm_file.biz_type='instance'}），
     * 不写 {@code bpm_ru_flow_instance.start_attachment_ids}、不进「附件」页。
     */
    private List<Long> extAttachmentIds;

    /**
     * 发起备注（选填，前端限制 200 字）
     *
     * <p>以 {@code start_remark} 写进流程变量：后续节点 / 网关表达式可以引用
     * {@code ${start_remark}}，详情页发起节点的变量快照里会以 {@code remark} 出现。
     */
    private String remark;
}
