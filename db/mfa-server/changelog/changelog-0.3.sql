--liquibase formatted sql

--changeset abel:202611281130-3 labels:rename-tables context:rename-tables
--comment: 统一表名 —— mfa-server 的表改 mfa_ 前缀（原 sys_mfa_* 的 sys_ 是历史误用）

RENAME TABLE
    `sys_mfa_factor`          TO `mfa_factor`,
    `sys_mfa_factor_template` TO `mfa_factor_template`,
    `sys_mfa_audit_log`       TO `mfa_audit_log`;

--rollback RENAME TABLE
--rollback     `mfa_factor`          TO `sys_mfa_factor`,
--rollback     `mfa_factor_template` TO `sys_mfa_factor_template`,
--rollback     `mfa_audit_log`       TO `sys_mfa_audit_log`;
