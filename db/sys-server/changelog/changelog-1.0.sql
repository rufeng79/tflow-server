--liquibase formatted sql

--changeset abel:202611251300-1 labels:post-org-columns context:post-org-columns
--comment: post 冗余公司 / 子公司 / 顶级部门 —— 候选池按「发起人所在」的 orgType 直接查岗位，不再每次沿部门树上溯

ALTER TABLE sys_server.post
    ADD COLUMN `company_id`    BIGINT NULL COMMENT '冗余：所属部门上溯到的公司 id（最近的 company 祖先）' AFTER `position_id`,
    ADD COLUMN `subsidiary_id` BIGINT NULL COMMENT '冗余：所属部门上溯到的子公司 id（最近的 subsidiary 祖先）' AFTER `company_id`,
    ADD COLUMN `top_dept_id`   BIGINT NULL COMMENT '冗余：所属部门上溯到的顶级部门 id（整条链上最高一级 dept 节点）' AFTER `subsidiary_id`;

CREATE INDEX idx_post_company_id
    ON sys_server.post (company_id);

CREATE INDEX idx_post_subsidiary_id
    ON sys_server.post (subsidiary_id);

CREATE INDEX idx_post_top_dept_id
    ON sys_server.post (top_dept_id);

--rollback DROP INDEX idx_post_top_dept_id ON sys_server.post;
--rollback DROP INDEX idx_post_subsidiary_id ON sys_server.post;
--rollback DROP INDEX idx_post_company_id ON sys_server.post;
--rollback ALTER TABLE sys_server.post DROP COLUMN `top_dept_id`;
--rollback ALTER TABLE sys_server.post DROP COLUMN `subsidiary_id`;
--rollback ALTER TABLE sys_server.post DROP COLUMN `company_id`;


--changeset abel:202611251300-2 labels:post-org-backfill context:post-org-backfill
--comment: 存量岗位回填三个冗余列 —— 沿部门树递归上溯：公司 / 子公司取最近的，顶级部门取最高一级的（口径与 PostRedundantRefresher 一致）

WITH RECURSIVE dept_chain AS (SELECT d.id        AS start_id,
                                     d.id        AS node_id,
                                     d.parent_id AS parent_id,
                                     d.dept_type AS dept_type,
                                     0           AS depth
                              FROM sys_server.dept d
                              UNION ALL
                              SELECT c.start_id, d.id, d.parent_id, d.dept_type, c.depth + 1
                              FROM dept_chain c
                                       JOIN sys_server.dept d ON d.id = c.parent_id
                              WHERE c.depth < 32),
               dept_org AS (SELECT start_id,
                                   CAST(SUBSTRING_INDEX(
                                                GROUP_CONCAT(CASE WHEN dept_type = 'company' THEN node_id END
                                                             ORDER BY depth), ',', 1) AS UNSIGNED) AS company_id,
                                   CAST(SUBSTRING_INDEX(
                                                GROUP_CONCAT(CASE WHEN dept_type = 'subsidiary' THEN node_id END
                                                             ORDER BY depth), ',', 1) AS UNSIGNED) AS subsidiary_id,
                                   CAST(SUBSTRING_INDEX(
                                                GROUP_CONCAT(CASE WHEN dept_type = 'dept' THEN node_id END
                                                             ORDER BY depth DESC), ',', 1) AS UNSIGNED) AS top_dept_id
                            FROM dept_chain
                            GROUP BY start_id)
UPDATE sys_server.post p
    JOIN dept_org o ON o.start_id = p.dept_id
SET p.company_id    = o.company_id,
    p.subsidiary_id = o.subsidiary_id,
    p.top_dept_id   = o.top_dept_id;

--rollback UPDATE sys_server.post SET company_id = NULL, subsidiary_id = NULL, top_dept_id = NULL;
