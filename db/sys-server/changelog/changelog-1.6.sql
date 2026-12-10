--liquibase formatted sql

--changeset abel:202611300930-1 labels:permission-snapshot context:permission-snapshot
--comment: 用户权限快照 —— 一行一用户，角色 id / 权限 id 各放一个 JSON 字段

-- 为什么一行一用户：
--   鉴权热路径（每个 hasAuthority 都会打一次内部接口）只需要「这个用户有哪些权限 id」。
--   按「用户 + 单个 role/perm」存行时，一个有 5 个角色、几百个权限的用户要返回几百行；
--   改成两个 JSON 数组后永远返回 1 行，反序列化一次就得到两个 Set。
--   角色不区分 scope，直接把 id 塞进数组。
--
-- expire_at 是这批角色里最早的到期时间：
--   快照是物化的，读的时候没法再按行过滤过期，所以把「最近会过期的时间点」记下来，
--   读取时一旦发现已过期就先重建这一行再读 —— 保证「直授的临时角色到期即失效」的语义不变。
CREATE TABLE sys_server.sys_user_permission_snapshot
(
    id          BIGINT AUTO_INCREMENT
        PRIMARY KEY,
    tenant_id   BIGINT   NOT NULL COMMENT '租户ID',
    user_id     BIGINT   NOT NULL COMMENT '用户ID（sys_user.id）',
    role_ids    JSON     NOT NULL COMMENT '角色 id 数组：sys_role.id',
    perm_ids    JSON     NOT NULL COMMENT '权限 id 数组：sys_permission.id（角色带的并集）',
    expire_at   DATETIME NULL COMMENT '角色里最早的到期时间，NULL 表示都不会过期',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '快照写入时间',
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '快照更新时间',
    CONSTRAINT uk_snapshot_user UNIQUE (user_id),
    INDEX idx_snapshot_tenant (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户权限快照：一行装下某用户的全部角色 / 权限 id';

--rollback DROP TABLE IF EXISTS sys_server.sys_user_permission_snapshot;


--changeset abel:202611300930-2 labels:permission-snapshot-backfill context:permission-snapshot-backfill
--comment: 用现有授权关系回填快照（角色数组 + 由角色带的权限数组 + 最早到期时间）


-- 角色：在职岗位带来的 ∪ 未过期的直授额外角色；同一个角色出现在两条链路上时只保留一个 id
INSERT INTO sys_server.sys_user_permission_snapshot (tenant_id, user_id, role_ids, perm_ids, expire_at)
SELECT u.tenant_id,
       u.user_id,
       CONCAT('[', GROUP_CONCAT(DISTINCT u.role_id ORDER BY u.role_id SEPARATOR ','), ']'),
       '[]',
       MIN(u.expire_at)
FROM (SELECT up.tenant_id, up.user_id, pr.role_id, NULL AS expire_at
      FROM sys_server.sys_user_post up
               INNER JOIN sys_server.sys_post_role pr ON pr.post_id = up.post_id
      WHERE up.status = 1
      UNION ALL
      SELECT uer.tenant_id, uer.user_id, uer.role_id, uer.expire_at
      FROM sys_server.sys_user_extra_role uer
      WHERE uer.expire_at IS NULL
         OR uer.expire_at > NOW()) u
GROUP BY u.tenant_id, u.user_id;

-- 权限：角色数组里每个角色在 role_perm 里的并集
UPDATE sys_server.sys_user_permission_snapshot s
SET s.perm_ids = COALESCE((SELECT CONCAT('[', GROUP_CONCAT(DISTINCT rp.perm_id ORDER BY rp.perm_id SEPARATOR ','), ']')
                           FROM sys_server.sys_role_perm rp
                           WHERE rp.tenant_id = s.tenant_id
                             AND JSON_CONTAINS(s.role_ids, CAST(rp.role_id AS JSON))), '[]');

--rollback DELETE FROM sys_server.sys_user_permission_snapshot;
