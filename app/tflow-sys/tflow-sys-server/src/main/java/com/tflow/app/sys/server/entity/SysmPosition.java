package com.tflow.app.sys.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * 新版「系统管理」职务 —— 对应表 {@code position}。
 *
 * <p><b>职务是扁平字典</b>：只有名称 / 编码 / 描述，既不再挂部门，
 * 也不再有上下级汇报关系。职务和部门的组合落到「岗位」（{@link SysmPost}）上，
 * 用户挂的是岗位，权限链路是「用户 → 岗位 → 角色 → 权限」。
 */
@Data
@TableName("sys_position")
public class SysmPosition {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private String posName;

    private String posCode;

    /**
     * 职务等级 —— 数字越小等级越高，列表和下拉都按它升序展示
     */
    private Integer posLevel;

    /**
     * 职务等级名称 —— 同一个等级下的职务共用一个名字（如 1 = 董事长级）
     */
    private String posLevelName;

    private String description;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;
}
