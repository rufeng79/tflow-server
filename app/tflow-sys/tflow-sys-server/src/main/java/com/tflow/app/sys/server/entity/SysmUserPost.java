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
 * 新版「系统管理」用户-岗位任职记录 —— 对应表 {@code user_post}。
 *
 * <p>一个用户可以同时持有多个岗位（主岗 + 兼岗），每条记录带独立的在职状态与起止时间。
 * 用户挂的是岗位，岗位再关联职务与部门。
 */
@Data
@TableName("sys_user_post")
public class SysmUserPost {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private Long userId;

    private Long postId;

    /**
     * 任职开始时间
     */
    private Date startAt;

    /**
     * 离任时间，null 表示在职
     *
     * <p>{@code ALWAYS}：显式传 {@code null} 表示恢复在职，必须落库。
     */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Date endAt;

    /**
     * 1 在职 / 0 离任
     */
    private Integer status;

    /**
     * 1 默认岗位 / 0 非默认
     *
     * <p>由管理员在「分配岗位」里维护，用户自己切换岗位时不会改这一列。
     * 用户还没有当前岗位时，默认岗位是它的兜底来源。
     */
    private Integer isDefault;

    /**
     * 1 当前登录岗位 / 0 非当前
     *
     * <p>token 里的部门 / 公司 / 岗位角色都取这个岗位；用户「切换岗位」只改这一列。
     * 一个用户最多只有一个当前岗位（应用层在事务里保证）。
     */
    private Integer isCurrent;
}
