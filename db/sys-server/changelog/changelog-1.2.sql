--liquibase formatted sql

--changeset abel:202611262100-1 labels:user-post-current context:user-post-current
--comment: 区分「默认岗位」与「当前登录岗位」—— user_post 增加 is_current。is_default 只在分配岗位里维护，切换岗位改 is_current

ALTER TABLE sys_server.user_post
    ADD COLUMN `is_current` TINYINT NOT NULL DEFAULT 0 COMMENT '1 当前登录岗位（token 中的部门/公司/岗位角色取该岗位）' AFTER `is_default`;

CREATE INDEX idx_user_post_user_current
    ON sys_server.user_post (user_id, is_current);

--rollback DROP INDEX idx_user_post_user_current ON sys_server.user_post;

--rollback ALTER TABLE sys_server.user_post DROP COLUMN `is_current`;


--changeset abel:202611262100-2 labels:user-post-current-backfill context:user-post-current-backfill
--comment: 存量回填：当前登录岗位先沿用默认岗位；没有默认岗位的历史数据取任职最早的在岗岗位，保证人人有当前岗位

UPDATE sys_server.user_post
SET is_current = 1
WHERE is_default = 1
  AND status = 1;

-- 兜底：有在岗岗位但一个默认标记都没有的（历史脏数据），取 id 最小的那条作为当前岗位。
-- 每个用户只挑一条，所以先按 user_id 取 MIN(id)，再排除已经有当前岗位的人。
UPDATE sys_server.user_post up
    JOIN (SELECT user_id, MIN(id) AS first_id
          FROM sys_server.user_post
          WHERE status = 1
          GROUP BY user_id) t ON t.first_id = up.id
SET up.is_current = 1
WHERE up.is_current = 0
  AND NOT EXISTS (SELECT 1
                  FROM (SELECT user_id FROM sys_server.user_post WHERE is_current = 1) c
                  WHERE c.user_id = up.user_id);

--rollback UPDATE sys_server.user_post SET is_current = 0;
