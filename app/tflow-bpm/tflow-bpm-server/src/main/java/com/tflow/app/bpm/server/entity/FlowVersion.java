package com.tflow.app.bpm.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("bpm_flow_version")
public class FlowVersion {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     *
     * <p>租户拦截器按这一列过滤 —— 租户 A 看不到租户 B 的流程数据。
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private Long definitionId;

    private Integer version;

    /** 版本描述（默认取主记录的 description） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String description;

    /**
     * 初始表单 id —— 该版本下 bpm_form 的 id，发起该版本的流程时用它。
     *
     * <p>{@code ALWAYS}：传 null 表示清空，必须落库。
     */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long initialFormId;

    /** 0 草稿 / 1 已部署 / 2 挂起 */
    private Integer status;

    private String bpmnXml;

    /** Flowable ACT_RE_DEPLOYMENT.ID_，草稿时为 null */
    private String flowableDeploymentId;

    /** Flowable ACT_RE_PROCDEF.ID_，草稿时为 null */
    private String flowableProcessDefId;

    private Date deployedAt;

    private Date suspendedAt;

    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Date updateTime;
}