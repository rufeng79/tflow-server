--liquibase formatted sql

--changeset abel:202611241320-1 labels:oauth-client-redirect-uri-text context:oauth-client-redirect-uri-text
--comment: sys_oauth_client.redirect_uri 改成 TEXT —— 一个客户端要能配多个回调地址（逗号分隔），varchar(256) 存不下几条

-- 读取侧（auth-server 的 DaoRegisteredClientRepository）本来就按逗号拆分，
-- 这里只放宽存储长度：TEXT 上限 65535 字节，足够放几十个回调地址。
ALTER TABLE sys_server.sys_oauth_client
    MODIFY COLUMN redirect_uri TEXT NULL COMMENT '回调地址（多个用逗号分隔）';

--rollback ALTER TABLE sys_server.sys_oauth_client MODIFY COLUMN redirect_uri VARCHAR(256) NULL COMMENT '回调地址';
