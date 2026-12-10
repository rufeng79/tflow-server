-- ============================================================================
-- 权限示例 —— sys-server 侧的授权数据（客户端 / 权限 / 角色 / 数据范围）
--
-- 在 sys_server 库执行：
--   mysql -uroot -p sys_server < example/db/02-sys-demo-permission.sql
--
-- 执行前先改下面三个变量：
--   @tenant_id    示例应用客户端归属的租户（1 = 平台）
--   @demo_user_id 授予示例权限的用户
--   @demo_post_id 该用户的一个在职岗位（数据范围挂在「岗位-角色」上）
--
-- 这个脚本做四件事，对应「四类权限」里需要落库的部分：
--   1. 注册两个示例客户端（internal-app-server / external-app-server）
--   2. 插入 9 条权限：1 菜单 + 3 按钮 + 5 接口（每个应用一套）
--   3. 建角色，把权限授给角色，再挂到岗位并指定数据范围（这一步是数据权限的关键）
--   4. 重建用户权限快照（鉴权热路径读的是快照，不是 role_perm）
--
-- 注意 sys_permission 的唯一键是 (tenant_id, perm_code) ——
-- 同一租户下 code 不能重复，所以两个示例应用的码前缀必须不同。
-- ============================================================================

SET @tenant_id = 1;
SET @demo_user_id = 1;
-- 取该用户的默认在职岗位；没有岗位的话这个脚本只会建权限、不会完成授权
SET @demo_post_id = (SELECT post_id
                     FROM sys_server.sys_user_post
                     WHERE user_id = @demo_user_id
                       AND status = 1
                     ORDER BY is_default DESC, id
                     LIMIT 1);

-- 打印一下变量，方便确认取到的是预期的那一条
SELECT @tenant_id AS tenant_id, @demo_user_id AS user_id, @demo_post_id AS post_id;


-- ----------------------------------------------------------------------------
-- 1. 客户端
--
-- is_platform_only = 0：不是平台内部专用客户端，租户也能用。
-- client_secret 用 {noop} 明文，只用于本地示例；真实环境走加密存储。
-- ----------------------------------------------------------------------------
INSERT INTO sys_server.sys_oauth_client
(tenant_id, is_platform_only, client_id, client_secret, scope, authorized_grant_types, redirect_uri,
 access_token_validity, refresh_token_validity, status, create_by, update_by, create_time, update_time)
SELECT @tenant_id, 0, 'internal-app-server', '{noop}C%iJ9xSNUj6Nf1hD', 'openid,read,write',
       'authorization_code,refresh_token,client_credentials',
       'https://www.myservice.xin/api/internal-app-server/login/oauth2/code/internal-app-server',
       3600, 86400, 1, 1, 1, NOW(), NOW()
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_server.sys_oauth_client WHERE client_id = 'internal-app-server');

INSERT INTO sys_server.sys_oauth_client
(tenant_id, is_platform_only, client_id, client_secret, scope, authorized_grant_types, redirect_uri,
 access_token_validity, refresh_token_validity, status, create_by, update_by, create_time, update_time)
SELECT @tenant_id, 0, 'external-app-server', '{noop}C%iJ9xSNUj6Nf1hD', 'openid,read,write',
       'authorization_code,refresh_token,client_credentials',
       'https://www.myservice.xin/api/external-app-server/login/oauth2/code/external-app-server',
       3600, 86400, 1, 1, 1, NOW(), NOW()
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_server.sys_oauth_client WHERE client_id = 'external-app-server');

SET @client_internal = (SELECT id FROM sys_server.sys_oauth_client WHERE client_id = 'internal-app-server');
SET @client_external = (SELECT id FROM sys_server.sys_oauth_client WHERE client_id = 'external-app-server');


-- ----------------------------------------------------------------------------
-- 2. 权限（菜单 / 按钮 / 接口 三类；数据权限在第 3 步通过 data_scope 体现）
--
-- perm_type 的取值直接决定它在前端起什么作用：
--   menu   → 进 GET /api/{app}/menus 的菜单树
--   button → 只被前端 useAccess() 消费，后端不校验
--   api    → 被 @PreAuthorize("hasAuthority('...')") 校验
--   data   → 被 @DataPerm 的数据权限解析器使用（本例是 internal-app:data:ticketList）
--
-- parent_id 全部留 NULL：示例只做一级菜单。
-- 真实项目里菜单会挂在「系统管理」之类的父菜单下，父菜单必须也是一个 menu 且有 path，
-- 否则前端 buildMenuRoutes 会把没有 path 的节点连同子节点一起丢掉。
-- ----------------------------------------------------------------------------
INSERT INTO sys_server.sys_permission
(tenant_id, is_platform_only, client_id, parent_id, perm_code, perm_name, perm_type, icon, component, path, http_method, sort)
VALUES
    -- ===== internal-app-server =====
    (@tenant_id, 0, @client_internal, NULL, 'internal-app:menu:ticket', '权限示例 · 工单', 'menu', 'safety',
     './demo/ticket', '/demo/ticket', NULL, 100),
    (@tenant_id, 0, @client_internal, NULL, 'internal-app:button:ticketCreate', '新建工单', 'button', NULL, NULL, NULL, NULL, 110),
    (@tenant_id, 0, @client_internal, NULL, 'internal-app:button:ticketUpdate', '编辑工单', 'button', NULL, NULL, NULL, NULL, 111),
    (@tenant_id, 0, @client_internal, NULL, 'internal-app:button:ticketDelete', '删除工单', 'button', NULL, NULL, NULL, NULL, 112),
    (@tenant_id, 0, @client_internal, NULL, 'internal-app:api:ticketList', '工单列表接口', 'api', NULL, NULL, '/api/internal-app-server/demo/tickets', 'GET', 120),
    (@tenant_id, 0, @client_internal, NULL, 'internal-app:api:ticketView', '工单详情接口', 'api', NULL, NULL, '/api/internal-app-server/demo/tickets/{id}', 'GET', 121),
    (@tenant_id, 0, @client_internal, NULL, 'internal-app:api:ticketCreate', '工单新建接口', 'api', NULL, NULL, '/api/internal-app-server/demo/tickets', 'POST', 122),
    (@tenant_id, 0, @client_internal, NULL, 'internal-app:api:ticketUpdate', '工单修改接口', 'api', NULL, NULL, '/api/internal-app-server/demo/tickets/{id}', 'PUT', 123),
    (@tenant_id, 0, @client_internal, NULL, 'internal-app:api:ticketDelete', '工单删除接口', 'api', NULL, NULL, '/api/internal-app-server/demo/tickets/{id}', 'DELETE', 124),
    (@tenant_id, 0, @client_internal, NULL, 'internal-app:data:ticketList', '工单列表数据范围', 'data', NULL, NULL, '/api/internal-app-server/demo/tickets', 'GET', 130),

    -- ===== external-app-server =====
    (@tenant_id, 0, @client_external, NULL, 'external-app:menu:ticket', '权限示例 · 工单', 'menu', 'safety',
     './demo/ticket', '/demo/ticket', NULL, 100),
    (@tenant_id, 0, @client_external, NULL, 'external-app:button:ticketCreate', '新建工单', 'button', NULL, NULL, NULL, NULL, 110),
    (@tenant_id, 0, @client_external, NULL, 'external-app:button:ticketUpdate', '编辑工单', 'button', NULL, NULL, NULL, NULL, 111),
    (@tenant_id, 0, @client_external, NULL, 'external-app:button:ticketDelete', '删除工单', 'button', NULL, NULL, NULL, NULL, 112),
    (@tenant_id, 0, @client_external, NULL, 'external-app:api:ticketList', '工单列表接口', 'api', NULL, NULL, '/api/external-app-server/demo/tickets', 'GET', 120),
    (@tenant_id, 0, @client_external, NULL, 'external-app:api:ticketView', '工单详情接口', 'api', NULL, NULL, '/api/external-app-server/demo/tickets/{id}', 'GET', 121),
    (@tenant_id, 0, @client_external, NULL, 'external-app:api:ticketCreate', '工单新建接口', 'api', NULL, NULL, '/api/external-app-server/demo/tickets', 'POST', 122),
    (@tenant_id, 0, @client_external, NULL, 'external-app:api:ticketUpdate', '工单修改接口', 'api', NULL, NULL, '/api/external-app-server/demo/tickets/{id}', 'PUT', 123),
    (@tenant_id, 0, @client_external, NULL, 'external-app:api:ticketDelete', '工单删除接口', 'api', NULL, NULL, '/api/external-app-server/demo/tickets/{id}', 'DELETE', 124),
    (@tenant_id, 0, @client_external, NULL, 'external-app:data:ticketList', '工单列表数据范围', 'data', NULL, NULL, '/api/external-app-server/demo/tickets', 'GET', 130)
ON DUPLICATE KEY UPDATE perm_name   = VALUES(perm_name),
                        perm_type   = VALUES(perm_type),
                        icon        = VALUES(icon),
                        component   = VALUES(component),
                        path        = VALUES(path),
                        http_method = VALUES(http_method),
                        sort        = VALUES(sort),
                        client_id   = VALUES(client_id);


-- ----------------------------------------------------------------------------
-- 3. 角色 + 授权 + 数据范围
--
-- 数据范围（data_scope）有 5 档，从窄到宽：SELF < DEPT < TOP_DEPT < SUBSIDIARY < COMPANY。
-- 同一权限点被多个角色配置时，取最宽的那一档。
-- 这里给 DEPT（本部门）—— 想立刻看出数据权限的效果，把它改成 SELF 或 COMPANY 再刷新页面即可。
-- ----------------------------------------------------------------------------
INSERT INTO sys_server.sys_role (tenant_id, role_name, role_code, remark)
SELECT @tenant_id, '权限示例 · 工单操作员', 'demo_ticket_operator', '配套 example 下的权限示例应用'
FROM DUAL
WHERE NOT EXISTS (SELECT 1
                  FROM sys_server.sys_role
                  WHERE tenant_id = @tenant_id
                    AND role_code = 'demo_ticket_operator');

SET @demo_role_id = (SELECT id
                     FROM sys_server.sys_role
                     WHERE tenant_id = @tenant_id
                       AND role_code = 'demo_ticket_operator');

-- 把两个应用的全部示例权限授给这个角色（INSERT IGNORE 利用 uk_role_perm 去重）
INSERT IGNORE INTO sys_server.sys_role_perm (tenant_id, role_id, perm_id)
SELECT @tenant_id, @demo_role_id, p.id
FROM sys_server.sys_permission p
WHERE p.tenant_id = @tenant_id
  AND p.client_id IN (@client_internal, @client_external);

-- 岗位-角色绑定，并指定数据范围
-- 没有岗位时这条不会插入（示例应用仍可跑，只是数据权限视为「未配置」= 不过滤）
INSERT INTO sys_server.sys_post_role (tenant_id, post_id, role_id, data_scope, data_scope_depts)
SELECT @tenant_id, @demo_post_id, @demo_role_id, 'DEPT', NULL
FROM DUAL
WHERE @demo_post_id IS NOT NULL
ON DUPLICATE KEY UPDATE data_scope = VALUES(data_scope);


-- ----------------------------------------------------------------------------
-- 4. 重建该用户的权限快照
--
-- 鉴权读的是 sys_user_permission_snapshot（一行装下 role_ids / perm_ids 两个 JSON 数组），
-- 直接改 role_perm 不会自动刷新它 —— 所以这里按「在职岗位角色 ∪ 未过期额外角色」重算一遍。
-- 也可以不管这段，去页面上随便保存一次该用户的角色配置，走同样的重建逻辑。
-- ----------------------------------------------------------------------------
INSERT INTO sys_server.sys_user_permission_snapshot (tenant_id, user_id, role_ids, perm_ids, expire_at)
SELECT u.tenant_id,
       u.user_id,
       COALESCE(CONCAT('[', GROUP_CONCAT(DISTINCT u.role_id ORDER BY u.role_id SEPARATOR ','), ']'), '[]'),
       '[]',
       MIN(u.expire_at)
FROM (SELECT up.tenant_id, up.user_id, pr.role_id, NULL AS expire_at
      FROM sys_server.sys_user_post up
               INNER JOIN sys_server.sys_post_role pr ON pr.post_id = up.post_id
      WHERE up.status = 1
        AND up.user_id = @demo_user_id
      UNION ALL
      SELECT uer.tenant_id, uer.user_id, uer.role_id, uer.expire_at
      FROM sys_server.sys_user_extra_role uer
      WHERE uer.user_id = @demo_user_id
        AND (uer.expire_at IS NULL OR uer.expire_at > NOW())) u
GROUP BY u.tenant_id, u.user_id
ON DUPLICATE KEY UPDATE role_ids = VALUES(role_ids), expire_at = VALUES(expire_at);

UPDATE sys_server.sys_user_permission_snapshot s
SET s.perm_ids = COALESCE((SELECT CONCAT('[', GROUP_CONCAT(DISTINCT rp.perm_id ORDER BY rp.perm_id SEPARATOR ','), ']')
                           FROM sys_server.sys_role_perm rp
                           WHERE rp.tenant_id = s.tenant_id
                             AND JSON_CONTAINS(s.role_ids, CAST(rp.role_id AS JSON))), '[]')
WHERE s.user_id = @demo_user_id;

-- 结果自查：应该能看到 role_ids / perm_ids 两个非空数组
SELECT user_id, role_ids, perm_ids FROM sys_server.sys_user_permission_snapshot WHERE user_id = @demo_user_id;
