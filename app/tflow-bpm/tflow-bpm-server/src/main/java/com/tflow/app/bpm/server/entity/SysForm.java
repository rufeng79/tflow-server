package com.tflow.app.bpm.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("bpm_form")
public class SysForm {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     *
     * <p>租户拦截器按这一列过滤 —— 租户 A 看不到租户 B 的流程数据。
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private Long flowId;

    private Long versionId;

    private String formKey;

    private String name;

    private String description;

    /** 表单设计器产出的 JSON 字符串 */
    private String formSchema;

    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Date updateTime;
}