package com.tflow.app.bpm.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * 流程授权 —— 一条记录表示「某个流程定义授权给某个岗位 / 某个用户」。
 *
 * <p>一个流程定义一条授权都没有时表示「不限制」，任何有发起权限的人都能发起
 * （存量流程定义因此不受影响）。一旦配了授权，就只对名单内的岗位 / 用户开放。
 *
 * <p>只存 id，名称不冗余：岗位改名、用户改姓名之后这里自动跟着变，
 * 展示时由 {@code FlowAuthService} 实时向 sys-server 取。
 */
@Data
@TableName("bpm_flow_auth")
public class FlowAuth {

    /** 授权对象：岗位 */
    public static final String AUTH_TYPE_POST = "post";

    /** 授权对象：用户 */
    public static final String AUTH_TYPE_USER = "user";

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private Long flowDefinitionId;

    /** {@link #AUTH_TYPE_POST} / {@link #AUTH_TYPE_USER} */
    private String authType;

    /** 岗位 id —— authType = post 时有值 */
    private Long postId;

    /** 用户 id —— authType = user 时有值 */
    private Long userId;

    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Date updateTime;
}
