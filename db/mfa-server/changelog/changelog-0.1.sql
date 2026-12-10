--liquibase formatted sql
-- 测试回滚表结构

--changeset abel:202610181350-1 labels:init context:init
--comment: init


-- ================================================================
-- 32. MFA 审计日志 - 表结构设计
-- 记录用户在 MFA 生命周期内的所有关键事件
-- 与 app/tflow-auth-db/design/mfa-sql.md §5 对应
-- insert-only：不允许 UPDATE / DELETE（由应用层规范保证）
-- ================================================================

-- ---------------------------------------------------------------
-- 1. MFA 审计日志表
-- ---------------------------------------------------------------

CREATE TABLE IF NOT EXISTS sys_mfa_audit_log
(
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',

    user_id         BIGINT       NOT NULL COMMENT '触发用户 ID，关联 sys_user.id',
    challenge_id    BIGINT       DEFAULT NULL COMMENT '关联 sys_mfa_challenge.id（§1 上线后回填，本期可空）',
    factor_id       BIGINT       DEFAULT NULL COMMENT '关联 sys_mfa_factor.id',
    factor_type     VARCHAR(32)  DEFAULT NULL COMMENT '因子类型: TOTP / EMAIL_CODE / SMS_CODE / WEBAUTHN / BACKUP_CODE',
    factor_name     VARCHAR(100) DEFAULT NULL COMMENT '因子名（冗余保存，避免关联查询）',

    action          VARCHAR(32)  NOT NULL COMMENT '动作: ENROLL / ENROLL_CONFIRM / UNBIND / CHALLENGE_ISSUE / CHALLENGE_VERIFY / TOKEN_ISSUE',
    outcome         VARCHAR(16)  NOT NULL COMMENT '结果: SUCCESS / FAILURE',
    failure_reason  VARCHAR(64)  DEFAULT NULL COMMENT '失败原因 code（如 runtime.factor.code-invalid）',

    client_ip       VARCHAR(64)  DEFAULT NULL COMMENT '客户端 IP',
    user_agent      VARCHAR(255) DEFAULT NULL COMMENT '客户端 User-Agent',
    source_app      VARCHAR(64)  DEFAULT NULL COMMENT '调用方应用名（如 tflow-bpm）',

    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '写入时间',

    PRIMARY KEY (id),
    KEY idx_user_id (user_id),
    KEY idx_challenge_id (challenge_id),
    KEY idx_create_time (create_time),
    KEY idx_action_outcome (action, outcome)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='MFA 审计日志（insert-only）';

CREATE TABLE IF NOT EXISTS sys_mfa_factor
(
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',

    user_id         BIGINT       NOT NULL COMMENT '用户 ID，关联 sys_user.id',
    factor_type     VARCHAR(32)  NOT NULL COMMENT '因子类型: TOTP / EMAIL_CODE / SMS_CODE / WEBAUTHN / BACKUP_CODE',
    factor_name     VARCHAR(100) NOT NULL COMMENT '用户友好名（iPhone 15, 工作邮箱）',

    status          TINYINT      NOT NULL DEFAULT 1
                    COMMENT '1=启用 0=禁用 2=待激活',

    -- ====== 类型相关字段（nullable 表示该列不适用此 type） ======
    -- TOTP
    totp_secret_enc VARCHAR(255)          DEFAULT NULL COMMENT 'AES-GCM(Base32 共享密钥)，TOTP 专用',

    -- EMAIL_CODE / SMS_CODE
    destination     VARCHAR(255)          DEFAULT NULL COMMENT '目标邮箱或手机号（脱敏存储或 hash）',

    -- WEBAUTHN
    credential_id   VARBINARY(255)        DEFAULT NULL COMMENT 'WebAuthn credential id',
    public_key      TEXT                  DEFAULT NULL COMMENT 'WebAuthn 公钥（base64 编码的 COSE）',
    sign_count      BIGINT                DEFAULT 0     COMMENT 'TOTP / WebAuthn 共用的单调递增防重放计数器（首次成功 verify 后写为 matched counter）',

    -- BACKUP_CODE（多个 8 位码, 序列化存储为 JSON 数组）
    backup_codes    JSON                  DEFAULT NULL COMMENT 'BACKUP_CODE 类型下的 8 个码的 bcrypt hash 列表',

    -- 时间
    enrolled_at     DATETIME              DEFAULT NULL COMMENT '激活时间（status=2 时为 NULL）',
    last_used_at    DATETIME              DEFAULT NULL COMMENT '最后一次使用时间',

    -- 审计
    create_by       BIGINT                DEFAULT NULL COMMENT '创建人（self = user_id）',
    update_by       BIGINT                DEFAULT NULL COMMENT '修改人',
    create_time     DATETIME              DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time     DATETIME              DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    PRIMARY KEY (id),
    KEY idx_user_type (user_id, factor_type),
    KEY idx_status (status),
    KEY idx_credential (credential_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户 MFA 因子绑定';


CREATE TABLE IF NOT EXISTS sys_mfa_factor_template
(
    id                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',

    template_code     VARCHAR(64)  NOT NULL COMMENT '模板唯一编码（UNIQUE）',
    template_name     VARCHAR(100) NOT NULL COMMENT '模板显示名',
    app_name          VARCHAR(64)  NOT NULL COMMENT '适用应用名（如 tflow-bpm / tflow-portal）',

    role_codes        JSON         NOT NULL COMMENT '适用的角色码列表（JSON 数组）',
    factor_expression JSON         NOT NULL COMMENT '因子表达式（AuthFactorNode JSON 树）',

    description       VARCHAR(500) DEFAULT NULL COMMENT '描述',

    enabled           TINYINT      NOT NULL DEFAULT 1 COMMENT '1=启用 0=禁用',
    priority          INT          NOT NULL DEFAULT 100 COMMENT '优先级（数字越小越高）',

    -- 审计（由 CommonMetaObjectHandler 自动填充）
    create_by         BIGINT       DEFAULT NULL COMMENT '创建人',
    update_by         BIGINT       DEFAULT NULL COMMENT '修改人',
    create_time       DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time       DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    PRIMARY KEY (id),
    UNIQUE KEY uk_template_code (template_code),
    KEY idx_app_enabled (app_name, enabled),
    KEY idx_priority (priority)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='MFA 因子模板（管理员定义）';

--rollback DROP TABLE IF EXISTS sys_mfa_factor_template;
--rollback DROP TABLE IF EXISTS sys_mfa_factor;
--rollback DROP TABLE IF EXISTS sys_mfa_audit_log;