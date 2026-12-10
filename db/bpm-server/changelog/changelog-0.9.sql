--liquibase formatted sql

--changeset abel:202611222200-1 labels:sys-file context:sys-file
--comment: sys_file 附件元数据表 —— 对象体进 RustFS(S3)，元数据与业务归属进这张表

-- 附件不挂 Flowable 的 ACT_HI_ATTACHMENT：那张表只有 name/type/url/bytes 几个字段，
-- 撑不住租户隔离、上传人、业务归属、鉴权下载；而且历史等级一关就查不到。
--
-- 两段式：先上传拿到 id（status=0 临时），审批提交时把 id 绑到 biz_id（status=1）。
-- 上传后没提交的临时文件由 FileCleanupTask 定期清掉。

CREATE TABLE sys_file
(
    id            BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
    tenant_id     BIGINT       NOT NULL COMMENT '租户ID',
    file_key      VARCHAR(512) NOT NULL COMMENT '对象存储 key：{tenantId}/{yyyyMM}/{uuid}.{ext}',
    original_name VARCHAR(255) NOT NULL COMMENT '上传时的原始文件名（仅展示，下载时还原）',
    ext           VARCHAR(32)  NULL COMMENT '扩展名（小写，不含点）',
    content_type  VARCHAR(128) NULL COMMENT 'MIME 类型',
    size          BIGINT       NOT NULL DEFAULT 0 COMMENT '字节数',
    sha256        CHAR(64)     NULL COMMENT '内容摘要（秒传 / 去重预留）',
    storage_type  VARCHAR(16)  NOT NULL DEFAULT 's3' COMMENT '存储介质：local / s3',
    bucket        VARCHAR(128) NULL COMMENT '桶名（local 介质时存根目录标识）',
    status        TINYINT      NOT NULL DEFAULT 0 COMMENT '0=临时（未绑定业务）1=已绑定',
    biz_type      VARCHAR(32)  NULL COMMENT '业务类型：task（审批附件）/ instance（流程附件）/ rich_text（意见内嵌图）',
    biz_id        BIGINT       NULL COMMENT '业务主键：biz_type=task 时是 biz_task.id',
    uploader_id   BIGINT       NULL COMMENT '上传人 id',
    uploader_name VARCHAR(64)  NULL COMMENT '上传人登录名',
    create_by     BIGINT       NULL COMMENT '创建人',
    update_by     BIGINT       NULL COMMENT '更新人',
    create_time   DATETIME     NULL COMMENT '创建时间',
    update_time   DATETIME     NULL COMMENT '更新时间',
    UNIQUE KEY uk_sys_file_key (file_key),
    KEY idx_sys_file_sha (tenant_id, sha256),
    KEY idx_sys_file_biz (tenant_id, biz_type, biz_id),
    KEY idx_sys_file_tmp (status, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='附件元数据（对象体在对象存储）';

--rollback DROP TABLE sys_file;
