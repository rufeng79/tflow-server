package com.tflow.app.sys.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * 字典项 —— 对应表 {@code dict_item}，下拉里的每一条。
 *
 * <p>{@code itemValue} 才是业务表里真正存的值，{@code itemLabel} 是展示文案。
 * 用 {@code dictCode} 而不是类型 id 关联：取值时少一次 join，字典项跟着类型一起删。
 */
@Data
@TableName("sys_dict_item")
public class SysmDictItem {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 所属字典编码（{@code dict_type.dict_code}） */
    private String dictCode;

    /** 展示文案 */
    private String itemLabel;

    /** 实际存值 —— 同一字典内唯一 */
    private String itemValue;

    /** 排序，越小越靠前 */
    private Integer sort;

    /** 1 启用 / 0 停用 */
    private Integer status;

    private String remark;

    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Date updateTime;
}
