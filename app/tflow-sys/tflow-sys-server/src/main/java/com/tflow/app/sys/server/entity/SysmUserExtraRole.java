package com.tflow.app.sys.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * 新版「系统管理」用户-额外角色绑定 —— 对应表 {@code user_extra_role}。
 *
 * <p>绕过职务、直接授予用户的角色，可带过期时间（如临时授权）。
 */
@Data
@TableName("sys_user_extra_role")
public class SysmUserExtraRole {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private Long userId;

    private Long roleId;

    /**
     * 授权岗位 —— 额外角色是「在某个岗位上」多给的，不是全局授权
     *
     * <p>历史数据为 {@code null}，按「不限岗位」处理。
     */
    private Long postId;

    /**
     * 覆盖同角色在 {@code post_role} 上的数据范围，{@code null} 表示不覆盖
     *
     * <p>{@code ALWAYS}：显式传 {@code null} 表示取消覆盖、回到岗位配置，必须落库。
     */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String dataScope;

    /**
     * 选填的部门 id，逗号分隔
     */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String dataScopeDepts;

    /**
     * 过期时间，null 表示永久有效
     *
     * <p>{@code ALWAYS}：显式传 {@code null} 表示改为永久有效，必须落库。
     */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Date expireAt;
}
