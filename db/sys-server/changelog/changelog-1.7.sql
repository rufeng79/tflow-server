--liquibase formatted sql

--changeset abel:202611300930-1 labels:permission-snapshot context:permission-snapshot
--comment: 用户权限快照 —— 一行一用户，角色 id / 权限 id 各放一个 JSON 字段

UPDATE sys_server.sys_oauth_client t SET t.is_platform_only = 0 WHERE t.id in (2,3,4);

--rollback UPDATE sys_server.sys_oauth_client t SET t.is_platform_only = 1 WHERE t.id in (2,3,4);
