-- ============================================================================
-- 权限示例（工单）—— 业务库建表脚本
--
-- 在示例应用的业务库里执行（默认 application-local.yml 指向 bpm_server）：
--   mysql -uroot -p bpm_server < example/db/01-bpm-demo-ticket.sql
--
-- 说明：
--   * demo_ticket 是「数据权限」示例的载体，四类权限码都围着它转。
--   * tenant_id / dept_id / create_by 三列是权限的关键：
--       tenant_id → 租户拦截器自动补条件，跨不了租户
--       dept_id   → 数据权限「部门范围」比对列（@DataPerm(deptColumn = "dept_id")）
--       create_by → 数据权限「仅本人」比对列（@DataPerm(userColumn = "create_by")）
-- ============================================================================

DROP TABLE IF EXISTS demo_ticket;

CREATE TABLE demo_ticket
(
    id          BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
    tenant_id   BIGINT       NOT NULL COMMENT '所属租户',
    title       VARCHAR(100) NOT NULL COMMENT '标题',
    content     VARCHAR(1000) NULL COMMENT '内容',
    status      TINYINT      NOT NULL DEFAULT 1 COMMENT '1 待处理 / 2 处理中 / 3 已完成',
    dept_id     BIGINT       NULL COMMENT '归属部门（数据权限按它过滤）',
    create_by   BIGINT       NULL COMMENT '创建人（数据权限「仅本人」按它过滤）',
    update_by   BIGINT       NULL COMMENT '修改人',
    create_time DATETIME     NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME     NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '修改时间',
    KEY idx_demo_ticket_tenant (tenant_id),
    KEY idx_demo_ticket_dept (dept_id),
    KEY idx_demo_ticket_create_by (create_by)
) COMMENT '权限示例：工单';


-- ----------------------------------------------------------------------------
-- 示例数据（可选）
--
-- 目的：让「数据权限」一眼能看出差别 —— 两条工单分别挂在两个不同部门下，
-- 用户在 DEPT 范围下只应看到自己部门那条，在 COMPANY 范围下两条都能看到。
--
-- 两个库如果在同一个 MySQL 实例，sys_server.sys_dept 可以直接取到部门 id；
-- 如果不在同一个实例，把下面这段删掉，用页面上的「新建」按钮造数据即可。
-- ----------------------------------------------------------------------------
SET @tenant_id = 1;
SET @dept_a = (SELECT id FROM sys_server.sys_dept ORDER BY id LIMIT 1);
SET @dept_b = (SELECT id FROM sys_server.sys_dept ORDER BY id LIMIT 1 OFFSET 1);

INSERT INTO demo_ticket (tenant_id, title, content, status, dept_id, create_by, update_by, create_time, update_time)
SELECT @tenant_id, '示例工单 · 部门 A', '这是一条用于验证数据权限的示例数据', 1, @dept_a, 1, 1, NOW(), NOW()
FROM DUAL
WHERE @dept_a IS NOT NULL;

INSERT INTO demo_ticket (tenant_id, title, content, status, dept_id, create_by, update_by, create_time, update_time)
SELECT @tenant_id, '示例工单 · 部门 B', '这条挂到另一个部门，用来对照可见性差异', 2, @dept_b, 1, 1, NOW(), NOW()
FROM DUAL
WHERE @dept_b IS NOT NULL;
