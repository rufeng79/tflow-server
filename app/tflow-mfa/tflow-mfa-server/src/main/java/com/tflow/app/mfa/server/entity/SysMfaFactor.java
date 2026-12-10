package com.tflow.app.mfa.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * 用户 MFA 因子绑定记录。
 *
 * <p>对应表 {@code mfa_factor}（DDL 见 {@code app/tflow-mfa/design/sql/2026-08-31_up_mfa_factor.sql}）。
 * <br>字段使用矩阵（哪些字段对哪种 type 有意义）见
 * {@code app/tflow-auth-db/design/mfa-sql.md} §2 字段使用矩阵。
 *
 * <p>audit 字段由 {@code com.tflow.mybatisplus.handler.CommonMetaObjectHandler} 自动填充，
 * 因此字段名必须为 {@code createBy / createTime / updateBy / updateTime}（驼峰）。
 */
@Data
@TableName("mfa_factor")
public class SysMfaFactor {

    /** 状态：禁用 */
    public static final int STATUS_DISABLED = 0;
    /** 状态：启用 */
    public static final int STATUS_ACTIVE = 1;
    /** 状态：待激活（enroll 后未 confirm） */
    public static final int STATUS_PENDING = 2;

    /** 因子类型：基于时间的一次性密码（RFC 6238） */
    public static final String TYPE_TOTP = "TOTP";
    /** 因子类型：邮箱验证码 */
    public static final String TYPE_EMAIL_CODE = "EMAIL_CODE";
    /** 因子类型：短信验证码 */
    public static final String TYPE_SMS_CODE = "SMS_CODE";
    /** 因子类型：FIDO2 / WebAuthn 硬件密钥或平台认证器 */
    public static final String TYPE_WEBAUTHN = "WEBAUTHN";
    /** 因子类型：一次性备份恢复码 */
    public static final String TYPE_BACKUP_CODE = "BACKUP_CODE";

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     *
     * <p>因子跟着用户走，用户属于哪个租户，因子就属于哪个租户 ——
     * 租户拦截器按这一列过滤这张表。
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private Long userId;

    /** 见 {@link #TYPE_TOTP} 等常量 */
    private String factorType;

    /** 用户友好名（如 "iPhone 15" / "工作邮箱"） */
    private String factorName;

    /** 见 {@link #STATUS_ACTIVE} 等常量 */
    private Integer status;

    // ====== TOTP ======
    /** AES-GCM(Base32(secret))，TOTP 类型必填，其余类型为 null */
    private String totpSecretEnc;

    // ====== EMAIL_CODE / SMS_CODE ======
    /** 目标邮箱或手机号（按 plan，原始值保存，TODO 决定脱敏策略） */
    private String destination;

    // ====== WEBAUTHN ======
    /** WebAuthn credential id（原始字节） */
    private byte[] credentialId;
    /** WebAuthn 公钥（base64 编码的 COSE_Key） */
    private String publicKey;
    /** TOTP / WebAuthn 共用的单调递增防重放计数器（首次成功 verify 后写为 matched counter） */
    private Long signCount;

    // ====== BACKUP_CODE ======
    /** 8 个码的 bcrypt hash 数组（JSON 字符串） */
    private String backupCodes;

    // ====== 时间 ======
    /** 激活时间（status=2 时为 null） */
    private Date enrolledAt;
    /** 最后一次使用时间（未使用过为 null） */
    private Date lastUsedAt;

    // ====== audit（由 CommonMetaObjectHandler 自动填充） ======
    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Date updateTime;
}