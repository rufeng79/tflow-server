package com.tflow.app.sys.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * 字典类型 —— 对应表 {@code dict_type}。
 *
 * <p>一类下拉一条记录，例如「流程分类」= {@code flow_category}。
 * 业务侧按 {@link #dictCode} 取选项（见 {@code SysmDictService#listOptions}），
 * 业务表里只存 {@code dict_item.item_value}。
 */
@Data
@TableName("sys_dict_type")
public class SysmDictType {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 字典编码 —— 业务侧按它取选项，租户内唯一 */
    private String dictCode;

    /** 字典名称 —— 维护页展示用 */
    private String dictName;

    private String remark;

    /** 1 启用 / 0 停用；停用后业务下拉取不到这个字典 */
    private Integer status;

    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Date updateTime;
}
