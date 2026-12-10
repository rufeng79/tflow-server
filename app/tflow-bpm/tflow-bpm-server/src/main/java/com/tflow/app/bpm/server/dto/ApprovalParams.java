package com.tflow.app.bpm.server.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * §13.6 审批任务请求体
 */
@Data
public class ApprovalParams {

    @NotBlank(message = "{validation.runtime.task.actioninvalid}")
    private String action;

    private String comment;

    /**
     * 驳回目标节点（userTask 的 taskDefKey）
     *
     * <p>只有 {@code action=return} 用；不传时退回上一个已完成节点。
     */
    private String targetTaskKey;

    /**
     * 转办 / 代办的目标用户（登录名）
     *
     * <p>{@code action=transfer} 时把任务处理人改成该人；{@code action=delegate} 时
     * 委派给该人代办（原处理人留作 owner，办完回到原处理人）。
     */
    private String targetAssignee;

    private Map<String, Object> variables;

    /**
     * 审批附件 id 列表
     *
     * <p>先调 {@code POST /api/bpm-server/files} 上传拿到 id，提交审批时回传；
     * 后端在审批事务里把附件绑到本次任务（{@code bpm_file.biz_type=task}）。
     * 这里只传 id，不传文件字节。
     */
    private List<Long> attachmentIds;

    /**
     * 节点表单里 Upload 字段上传的附件 id（前端从 {@code variables} 里收集）
     *
     * <p>与 {@link #attachmentIds}（审批面板「添加附件」传的）分开：这些是填单时传的文件，
     * <b>只绑到当前任务上</b>（{@code bpm_file.biz_type='task'}），
     * 不写 {@code bpm_ru_task.attachment_ids}、不进「附件」页。
     */
    private List<Long> extAttachmentIds;
}