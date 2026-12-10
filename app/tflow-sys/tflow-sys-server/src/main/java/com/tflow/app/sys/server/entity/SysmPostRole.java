package com.tflow.app.sys.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 新版「系统管理」岗位-角色绑定 —— 对应表 {@code post_role}。
 *
 * <p>岗位带上角色，角色再带权限 —— 这是权限链路的主干。
 * 职务只是字典，不再挂角色。
 */
@Data
@TableName("sys_post_role")
public class SysmPostRole {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private Long postId;

    private Long roleId;

    /**
     * 数据权限范围 —— {@link com.tflow.app.sys.api.dto.DataScopeType} 的名字
     *
     * <p>挂在「岗位 + 角色」上：同一个人在不同岗位上拿同一个角色，可以看到的数据范围可以不同。
     */
    private String dataScope;

    /**
     * 选填的部门 id，逗号分隔 —— 填了就在 {@code dataScope} 的基础上再限定到这些部门
     *
     * <p>{@code ALWAYS}：清空时要落 {@code null}，不能用「非空才更新」的默认策略。
     */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String dataScopeDepts;
}
