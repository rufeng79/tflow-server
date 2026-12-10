--liquibase formatted sql

--changeset abel:202611261900-1 labels:user-post-default context:user-post-default
--comment: 用户所属部门改由「默认岗位」决定 —— user_post 增加 is_default，按存量 user.dept_id 回填，随后删掉 user.dept_id

ALTER TABLE sys_server.user_post
    ADD COLUMN `is_default` TINYINT NOT NULL DEFAULT 0 COMMENT '1 默认岗位（用户所属部门取该岗位的部门）' AFTER `status`;

CREATE INDEX idx_user_post_user_default
    ON sys_server.user_post (user_id, is_default);

--rollback DROP INDEX idx_user_post_user_default ON sys_server.user_post;

--rollback ALTER TABLE sys_server.user_post DROP COLUMN `is_default`;


--changeset abel:202611261900-2 labels:user-post-default-backfill context:user-post-default-backfill
--comment: 存量回填默认岗位：① 只有一个在岗岗位的直接置默认 ② 多岗位时优先匹配原 user.dept_id ③ 仍未命中的取任职最早的一个兜底，保证人人有部门

-- ① 单岗位用户
UPDATE sys_server.user_post up
    JOIN (SELECT user_id, MIN(id) AS only_id
          FROM sys_server.user_post
          WHERE status = 1
          GROUP BY user_id
          HAVING COUNT(*) = 1) t ON t.only_id = up.id
SET up.is_default = 1
WHERE up.status = 1;

-- ② 多岗位用户：岗位所属部门 = 原 user.dept_id 的那个岗位。
--    注意「每个用户只挑一条」：同一条 UPDATE 里 NOT EXISTS 看到的是语句开始时的快照，
--    若一个用户有多个岗位都落在原部门下，会一次标出多个默认岗。
UPDATE sys_server.user_post up
    JOIN (SELECT up2.user_id, MIN(up2.id) AS pick_id
          FROM sys_server.user_post up2
                   JOIN sys_server.post p ON p.id = up2.post_id
                   JOIN sys_server.user u ON u.id = up2.user_id
          WHERE up2.status = 1
            AND u.dept_id IS NOT NULL
            AND p.dept_id = u.dept_id
          GROUP BY up2.user_id) t ON t.pick_id = up.id
SET up.is_default = 1
WHERE up.is_default = 0
  AND NOT EXISTS (SELECT 1
                  FROM (SELECT user_id FROM sys_server.user_post WHERE is_default = 1) d
                  WHERE d.user_id = up.user_id);

-- ③ 兜底：仍无默认岗位的，取任职记录最早（id 最小）的在岗岗位
UPDATE sys_server.user_post up
    JOIN (SELECT user_id, MIN(id) AS first_id
          FROM sys_server.user_post
          WHERE status = 1
          GROUP BY user_id) t ON t.first_id = up.id
SET up.is_default = 1
WHERE up.is_default = 0
  AND NOT EXISTS (SELECT 1
                  FROM (SELECT user_id FROM sys_server.user_post WHERE is_default = 1) d
                  WHERE d.user_id = up.user_id);

--rollback UPDATE sys_server.user_post SET is_default = 0;


--changeset abel:202611261900-3 labels:user-company-by-default-post context:user-company-by-default-post
--comment: 所属公司 / 子公司改为按默认岗位的部门回填（post 表已有这两列的冗余值）

UPDATE sys_server.user u
    JOIN sys_server.user_post up ON up.user_id = u.id AND up.is_default = 1 AND up.status = 1
    JOIN sys_server.post p ON p.id = up.post_id
SET u.company_id    = p.company_id,
    u.subsidiary_id = p.subsidiary_id;

--rollback UPDATE sys_server.user SET company_id = NULL, subsidiary_id = NULL;


--changeset abel:202611261900-4 labels:user-drop-dept-column context:user-drop-dept-column
--comment: 部门不再是用户的属性 —— 删掉 user.dept_id（外键、索引一起）

ALTER TABLE sys_server.user DROP FOREIGN KEY user_ibfk_1;

DROP INDEX dept_id ON sys_server.user;

ALTER TABLE sys_server.user DROP COLUMN `dept_id`;

--rollback ALTER TABLE sys_server.user ADD COLUMN `dept_id` BIGINT NULL COMMENT '人事主编制部门';

--rollback CREATE INDEX dept_id ON sys_server.user (dept_id);

--rollback ALTER TABLE sys_server.user ADD CONSTRAINT user_ibfk_1 FOREIGN KEY (dept_id) REFERENCES sys_server.dept (id);
