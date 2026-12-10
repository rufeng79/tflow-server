package com.tflow.app.mfa.server.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * MFA 审计日志（{@code mfa-sql.md} §5）。
 *
 * <p><b>insert-only：</b>本表不允许 UPDATE / DELETE（应用层规范保证）。
 * <br>因此 <b>不带</b> {@code createBy / updateBy / updateTime} audit 字段，
 * 也不参与 {@code CommonMetaObjectHandler} 自动填充。
 * <br>{@code create_time} 由 DB 默认 {@code CURRENT_TIMESTAMP} 写入。
 */
@Data
@TableName("mfa_audit_log")
public class SysMfaAuditLog {

    // ====== action ======

    /** 发起绑定（§2.2 enroll） */
    public static final String ACTION_ENROLL = "ENROLL";
    /** 确认绑定（§2.3 enroll-confirm） */
    public static final String ACTION_ENROLL_CONFIRM = "ENROLL_CONFIRM";
    /** 解绑（§2.4 disable） */
    public static final String ACTION_UNBIND = "UNBIND";
    /** 发起 challenge（§1，后续任务） */
    public static final String ACTION_CHALLENGE_ISSUE = "CHALLENGE_ISSUE";
    /** 验证 challenge（§1/§3，后续任务） */
    public static final String ACTION_CHALLENGE_VERIFY = "CHALLENGE_VERIFY";
    /** 签发 mfa_token（§4，后续任务） */
    public static final String ACTION_TOKEN_ISSUE = "TOKEN_ISSUE";

    // ====== outcome ======

    public static final String OUTCOME_SUCCESS = "SUCCESS";
    public static final String OUTCOME_FAILURE = "FAILURE";

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;
    private Long challengeId;
    private Long factorId;
    private String factorType;
    private String factorName;

    private String action;
    private String outcome;
    private String failureReason;

    private String clientIp;
    private String userAgent;
    private String sourceApp;

    /** DB 默认 {@code CURRENT_TIMESTAMP}；写入后由 SELECT 回读 */
    private Date createTime;
}