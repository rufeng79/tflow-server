--liquibase formatted sql

--changeset abel:202611091740-1 labels:init-table context:init-table
--comment: init-table

--rollback DROP TABLE IF EXISTS sys_server.user_position;
--rollback DROP TABLE IF EXISTS sys_server.user_extra_role;
--rollback DROP TABLE IF EXISTS sys_server.user;
--rollback DROP TABLE IF EXISTS sys_server.sys_oauth_client;
--rollback DROP TABLE IF EXISTS sys_server.role_perm;
--rollback DROP TABLE IF EXISTS sys_server.position_role;
--rollback DROP TABLE IF EXISTS sys_server.role;
--rollback DROP TABLE IF EXISTS sys_server.position;
--rollback DROP TABLE IF EXISTS sys_server.permission;
--rollback DROP TABLE IF EXISTS sys_server.dept;

create table sys_server.dept
(
    id          bigint auto_increment
        primary key,
    parent_id   bigint null,
    dept_name   varchar(100) not null,
    dept_code   varchar(50)  not null,
    short_name  varchar(100) null comment '机构简称',
    dept_type   varchar(20) null comment '机构类型：company 公司 / subsidiary 子公司 / dept 部门',
    phone       varchar(50) null comment '电话',
    fax         varchar(50) null comment '传真',
    address     varchar(255) null comment '地址',
    remark      varchar(500) null comment '备注',
    sort        int      default 0 null,
    create_time datetime default CURRENT_TIMESTAMP null,
    constraint dept_code
        unique (dept_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

create table sys_server.permission
(
    id          bigint auto_increment
        primary key,
    parent_id   bigint null comment '父级权限 id，null 表示顶级',
    client_id   bigint       not null comment '关联 sys_oauth_client',
    perm_code   varchar(100) not null comment '权限标识',
    perm_name   varchar(100) not null,
    perm_type   varchar(20)  not null comment 'menu/api/button',
    icon        varchar(100) null comment '菜单图标（@ant-design/icons 导出名）',
    component   varchar(255) null comment '组件路径',
    path        varchar(255) null comment '路由路径（menu）或接口路径（api）',
    http_method varchar(20) null comment '请求方法（仅 api 类型有意义）',
    sort        int default 0 null comment '排序，越小越靠前',
    constraint perm_code
        unique (perm_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

create index idx_permission_parent_id
    on sys_server.permission (parent_id);

create index idx_permission_perm_type
    on sys_server.permission (perm_type);

create table sys_server.position
(
    id                 bigint auto_increment
        primary key,
    dept_id            bigint       not null,
    parent_position_id bigint null comment '上级业务职务',
    pos_name           varchar(100) not null comment '职务名称',
    pos_code           varchar(50)  not null,
    description        varchar(500) null,
    create_time        datetime default CURRENT_TIMESTAMP null comment '创建时间',
    constraint pos_code
        unique (pos_code),
    constraint position_ibfk_1
        foreign key (dept_id) references sys_server.dept (id),
    constraint position_ibfk_2
        foreign key (parent_position_id) references sys_server.position (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

create index dept_id
    on sys_server.position (dept_id);

create index parent_position_id
    on sys_server.position (parent_position_id);

create table sys_server.role
(
    id        bigint auto_increment
        primary key,
    role_name varchar(100) not null,
    role_code varchar(50)  not null,
    remark    varchar(500) null,
    constraint role_code
        unique (role_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

create table sys_server.position_role
(
    id          bigint auto_increment
        primary key,
    position_id bigint not null,
    role_id     bigint not null,
    constraint uk_pos_role
        unique (position_id, role_id),
    constraint position_role_ibfk_1
        foreign key (position_id) references sys_server.position (id),
    constraint position_role_ibfk_2
        foreign key (role_id) references sys_server.role (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

create index role_id
    on sys_server.position_role (role_id);

create table sys_server.role_perm
(
    id      bigint auto_increment
        primary key,
    role_id bigint not null,
    perm_id bigint not null,
    constraint uk_role_perm
        unique (role_id, perm_id),
    constraint role_perm_ibfk_1
        foreign key (role_id) references sys_server.role (id),
    constraint role_perm_ibfk_2
        foreign key (perm_id) references sys_server.permission (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

create index perm_id
    on sys_server.role_perm (perm_id);

create table sys_server.sys_oauth_client
(
    id                     bigint auto_increment comment 'ID'
        primary key,
    client_id              varchar(32) not null comment '客户端ID',
    client_secret          varchar(256) null comment '客户端秘钥',
    scope                  varchar(256) null comment '授权范围',
    authorized_grant_types varchar(256) null comment '授权类型',
    redirect_uri           varchar(256) null comment '回调地址',
    access_token_validity  int null comment '访问令牌有效期（秒）',
    refresh_token_validity int null comment '刷新令牌有效期（秒）',
    additional_information varchar(4096) null comment '附加信息',
    status                 tinyint default 1 null,
    create_by              bigint null comment '创建人',
    update_by              bigint null comment '修改人',
    create_time            datetime null comment '创建时间',
    update_time            datetime null comment '更新时间'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Client 信息表';

create table sys_server.user
(
    id           bigint auto_increment
        primary key,
    dept_id      bigint null comment '人事主编制部门',
    leader_id    bigint null comment '行政直接上级（用户id）',
    username     varchar(50)  not null,
    display_name varchar(100) not null,
    email        varchar(100) null,
    password     varchar(100) null comment '登录密码（加密哈希）',
    status       tinyint  default 1 null comment '1启用 0禁用',
    create_time  datetime default CURRENT_TIMESTAMP null,
    constraint username
        unique (username),
    constraint user_ibfk_1
        foreign key (dept_id) references sys_server.dept (id),
    constraint user_ibfk_2
        foreign key (leader_id) references sys_server.user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

create index dept_id
    on sys_server.user (dept_id);

create index leader_id
    on sys_server.user (leader_id);

create table sys_server.user_extra_role
(
    id        bigint auto_increment
        primary key,
    user_id   bigint not null,
    role_id   bigint not null,
    expire_at datetime null comment '过期时间，null永久',
    constraint uk_user_extra_role
        unique (user_id, role_id),
    constraint user_extra_role_ibfk_1
        foreign key (user_id) references sys_server.user (id),
    constraint user_extra_role_ibfk_2
        foreign key (role_id) references sys_server.role (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

create index role_id
    on sys_server.user_extra_role (role_id);

create table sys_server.user_position
(
    id          bigint auto_increment
        primary key,
    user_id     bigint not null,
    position_id bigint not null,
    start_at    datetime default CURRENT_TIMESTAMP null,
    end_at      datetime null,
    status      tinyint  default 1 null comment '1在职 0离任',
    constraint uk_user_pos
        unique (user_id, position_id),
    constraint user_position_ibfk_1
        foreign key (user_id) references sys_server.user (id),
    constraint user_position_ibfk_2
        foreign key (position_id) references sys_server.position (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

create index position_id
    on sys_server.user_position (position_id);


--changeset abel:202611091740-2 labels:init-user context:init-user
--comment: init-user

--rollback DELETE FROM sys_server.user_extra_role WHERE id = 1;
--rollback DELETE FROM sys_server.role WHERE id = 1;
--rollback DELETE FROM sys_server.user WHERE id = 1;

-- user
INSERT INTO sys_server.user (id, dept_id, leader_id, username, display_name, email, password, status, create_time)
VALUES (1, null, null, 'admin', '系统管理员', 'admin@tflow.local',
        '{bcrypt}$2a$10$cU5aRohPZBZ4e5dZCR/g1eWhZ7CKMMFIoDhhI8iBRa4TmpCViP6wi', 1, '2026-01-01 09:00:00');


INSERT INTO sys_server.role (id, role_name, role_code, remark)
VALUES (1, '超级管理员', 'super_admin', '拥有系统全部权限');


INSERT INTO sys_server.user_extra_role (id, user_id, role_id, expire_at)
VALUES (1, 1, 1, null);


--changeset abel:202611091740-3 labels:init-client context:init-client
--comment: init-client

--rollback DELETE FROM sys_server.sys_oauth_client WHERE id IN (1,2,3,4);

INSERT INTO sys_server.sys_oauth_client (id, client_id, client_secret, scope, authorized_grant_types, redirect_uri,
                                         access_token_validity, refresh_token_validity, additional_information, status,
                                         create_by, update_by, create_time, update_time)
VALUES (1, 'auth-server', '{noop}${oauth2.client.secret.auth-server}', 'openid,read,write',
        'authorization_code,refresh_token,client_credentials',
        'https://admin.${env.prefix}${oauth2.domain}/api/auth-server/login/oauth2/code/auth-server', 3600, 86400, null, 1, 1, 1,
        NOW(), NOW());
INSERT INTO sys_server.sys_oauth_client (id, client_id, client_secret, scope, authorized_grant_types, redirect_uri,
                                         access_token_validity, refresh_token_validity, additional_information, status,
                                         create_by, update_by, create_time, update_time)
VALUES (2, 'bpm-server', '{noop}${oauth2.client.secret.bpm-server}', 'openid,read,write',
        'authorization_code,refresh_token,client_credentials',
        'https://admin.${env.prefix}${oauth2.domain}/api/bpm-server/login/oauth2/code/bpm-server', 3600, 86400, null, 1, 1, 1, NOW(),
        NOW());
INSERT INTO sys_server.sys_oauth_client (id, client_id, client_secret, scope, authorized_grant_types, redirect_uri,
                                         access_token_validity, refresh_token_validity, additional_information, status,
                                         create_by, update_by, create_time, update_time)
VALUES (3, 'mfa-server', '{noop}${oauth2.client.secret.mfa-server}', 'openid,read,write',
        'authorization_code,refresh_token,client_credentials',
        'https://admin.${env.prefix}${oauth2.domain}/api/mfa-server/login/oauth2/code/mfa-server', 3600, 86400, null, 1, 1, 1, NOW(),
        NOW());
INSERT INTO sys_server.sys_oauth_client (id, client_id, client_secret, scope, authorized_grant_types, redirect_uri,
                                         access_token_validity, refresh_token_validity, additional_information, status,
                                         create_by, update_by, create_time, update_time)
VALUES (4, 'sys-server', '{noop}${oauth2.client.secret.sys-server}', 'openid,read,write',
        'authorization_code,refresh_token,client_credentials',
        'https://admin.${env.prefix}${oauth2.domain}/api/sys-server/login/oauth2/code/sys-server', 3600, 86400, null, 1, 1, 1, NOW(),
        NOW());
