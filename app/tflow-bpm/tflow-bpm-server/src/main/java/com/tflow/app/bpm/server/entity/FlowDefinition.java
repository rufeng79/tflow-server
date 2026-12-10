package com.tflow.app.bpm.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("bpm_flow_definition")
public class FlowDefinition {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     *
     * <p>租户拦截器按这一列过滤 —— 租户 A 看不到租户 B 的流程数据。
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private String flowKey;

    private String name;

    private String category;

    private String description;

    /** 当前生效（已部署/已激活）的最新版本号，没有生效版本时为 null */
    private Integer latestVersion;

    /** 最近一次部署时间，未部署时为 null */
    private Date lastDeployedAt;

    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Date updateTime;
}