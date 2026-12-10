--liquibase formatted sql

-- 文件名故意排在 0.3 之后：liquibase 的 includeAll 按文件名字典序执行，
-- 这里的初始化数据要读 sys_server.tenant 表（0.3 才建），叫 0.14 会跑到它前面去。

--changeset abel:202611281000-1 labels:dict-table context:dict-table
--comment: 新增数据字典 —— 系统内的枚举下拉统一由字典维护，业务表只存取值

-- 字典类型：一类下拉（例如「流程分类」），按租户隔离 —— 每个商户可以维护自己的一套。
CREATE TABLE sys_server.dict_type
(
    id          BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
    tenant_id   BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
    dict_code   VARCHAR(64)  NOT NULL COMMENT '字典编码（业务侧按它取选项）',
    dict_name   VARCHAR(100) NOT NULL COMMENT '字典名称',
    remark      VARCHAR(500) NULL COMMENT '备注',
    status      TINYINT      NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
    create_by   BIGINT       NULL COMMENT '创建人ID',
    update_by   BIGINT       NULL COMMENT '更新人ID',
    create_time DATETIME     NULL COMMENT '创建时间',
    update_time DATETIME     NULL COMMENT '更新时间',
    CONSTRAINT uk_dict_type_tenant_code UNIQUE (tenant_id, dict_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='字典类型';

-- 字典项：下拉里的每一条。item_value 才是业务表里真正存的值，item_label 是展示文案。
CREATE TABLE sys_server.dict_item
(
    id          BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
    tenant_id   BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
    dict_code   VARCHAR(64)  NOT NULL COMMENT '所属字典编码（dict_type.dict_code）',
    item_label  VARCHAR(100) NOT NULL COMMENT '展示文案',
    item_value  VARCHAR(100) NOT NULL COMMENT '实际存值',
    sort        INT          NOT NULL DEFAULT 0 COMMENT '排序，越小越靠前',
    status      TINYINT      NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
    remark      VARCHAR(500) NULL COMMENT '备注',
    create_by   BIGINT       NULL COMMENT '创建人ID',
    update_by   BIGINT       NULL COMMENT '更新人ID',
    create_time DATETIME     NULL COMMENT '创建时间',
    update_time DATETIME     NULL COMMENT '更新时间',
    CONSTRAINT uk_dict_item_tenant_code_value UNIQUE (tenant_id, dict_code, item_value)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='字典项';

CREATE INDEX idx_dict_item_tenant_code ON sys_server.dict_item (tenant_id, dict_code, sort);

--rollback DROP TABLE IF EXISTS sys_server.dict_item;
--rollback DROP TABLE IF EXISTS sys_server.dict_type;


--changeset abel:202611281000-2 labels:dict-flow-category context:dict-flow-category
--comment: 给存量租户补「流程分类」字典 —— 原先写死在前端的 人事/财务/行政/IT/其他

-- 流程定义表的 category 存的就是这几个中文值，所以 item_value 直接用同名文案，
-- 存量流程定义不需要做数据迁移。
INSERT INTO sys_server.dict_type (tenant_id, dict_code, dict_name, remark, status, create_time, update_time)
SELECT t.id, 'flow_category', '流程分类', '流程定义的分类下拉', 1, NOW(), NOW()
FROM sys_server.tenant t
WHERE NOT EXISTS (SELECT 1
                  FROM sys_server.dict_type d
                  WHERE d.tenant_id = t.id
                    AND d.dict_code = 'flow_category');

INSERT INTO sys_server.dict_item (tenant_id, dict_code, item_label, item_value, sort, status, create_time, update_time)
SELECT d.tenant_id, d.dict_code, v.label, v.label, v.sort, 1, NOW(), NOW()
FROM sys_server.dict_type d
         JOIN (SELECT '人事' AS label, 10 AS sort
               UNION ALL
               SELECT '财务', 20
               UNION ALL
               SELECT '行政', 30
               UNION ALL
               SELECT 'IT', 40
               UNION ALL
               SELECT '其他', 50) v
WHERE d.dict_code = 'flow_category'
  AND NOT EXISTS (SELECT 1
                  FROM sys_server.dict_item i
                  WHERE i.tenant_id = d.tenant_id
                    AND i.dict_code = d.dict_code
                    AND i.item_value = v.label);

--rollback DELETE FROM sys_server.dict_item WHERE dict_code = 'flow_category';
--rollback DELETE FROM sys_server.dict_type WHERE dict_code = 'flow_category';
