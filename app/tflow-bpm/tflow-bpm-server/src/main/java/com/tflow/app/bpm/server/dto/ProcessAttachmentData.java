package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.Date;

/**
 * 流程实例附件条目。
 *
 * <p>数据来源：{@code bpm_ru_flow_instance.start_attachment_ids}（发起节点的附件）与
 * {@code bpm_ru_task.attachment_ids}（各审批节点的附件），再按 id 批量回查
 * {@code bpm_file} 拿文件名 / 大小 / 上传人。
 *
 * <p>{@code category} 区分来源：{@code start} 是发起时上传的，
 * {@code approval} 是审批过程中上传的。
 */
@Data
public class ProcessAttachmentData {

    /** 发起流程时上传的附件 */
    public static final String CATEGORY_START = "start";

    /** 审批过程中上传的附件 */
    public static final String CATEGORY_APPROVAL = "approval";

    /** 附件 id，形如 {@code ATT-5005}（与 PROC- / TASK- 前缀风格一致） */
    private String id;

    /** 原始文件名 */
    private String name;

    /** 字节数 */
    private Long size;

    /** 来源：start（发起）/ approval（审批） */
    private String category;

    /** 上传人用户 id */
    private Long uploaderId;

    /** 上传人登录名 */
    private String uploaderName;

    /** 节点元素 id（BPMN userTask id）；发起附件为空串 */
    private String nodeId;

    /** 节点名称；发起附件为「发起申请」 */
    private String nodeName;

    /** 上传时间 */
    private Date uploadedAt;
}
