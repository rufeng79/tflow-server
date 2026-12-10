package com.tflow.app.mfa.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * MFA 因子模板（{@code mfa-sql.md} §4）—— 管理员定义的因子组合规则。
 *
 * <p>{@code factorExpression} / {@code roleCodes} 在 DB 中存为 JSON 字符串；
 * 业务层解析为 {@link com.tflow.app.mfa.server.factor.AuthFactorNode} / {@code List<String>}。
 *
 * <p>audit 字段由 {@code com.tflow.mybatisplus.handler.CommonMetaObjectHandler} 自动填充，
 * 字段名必须为 {@code createBy / createTime / updateBy / updateTime}（驼峰）。
 */
@Data
@TableName("mfa_factor_template")
public class SysMfaFactorTemplate {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String templateCode;

    private String templateName;

    private String appName;

    /** JSON 字符串：{@code ["ADMIN","USER_ADMIN",...]} */
    private String roleCodes;

    /** JSON 字符串：{@link com.tflow.app.mfa.server.factor.AuthFactorNode} 树 */
    private String factorExpression;

    private String description;

    /** 1=启用 0=禁用 */
    private Integer enabled;

    /** 数字越小优先级越高 */
    private Integer priority;

    // ====== audit ======
    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Date updateTime;
}