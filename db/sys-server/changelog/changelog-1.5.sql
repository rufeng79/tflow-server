--liquibase formatted sql

--changeset abel:202611281130-2 labels:rename-tables context:rename-tables
--comment: 统一表名 —— sys-server 的业务表统一 sys_ 前缀

-- 编号取 0.99 是为了「一定排在最后」（includeAll 按字典序，0.31 会插到 0.30 和 0.4 之间）。
-- 与 bpm-server 的 0.99 同理：历史 changelog 保持原样，这里一次性改名。
-- 表名前缀本来就是 sys_ 的（sys_oauth_client）不动。
RENAME TABLE
    `dept`            TO `sys_dept`,
    `position`        TO `sys_position`,
    `post`            TO `sys_post`,
    `post_role`       TO `sys_post_role`,
    `role`            TO `sys_role`,
    `role_perm`       TO `sys_role_perm`,
    `tenant`          TO `sys_tenant`,
    `user`            TO `sys_user`,
    `user_extra_role` TO `sys_user_extra_role`,
    `user_post`       TO `sys_user_post`,
    `dict_type`       TO `sys_dict_type`,
    `dict_item`       TO `sys_dict_item`,
    `permission`      TO `sys_permission`;

--rollback RENAME TABLE
--rollback     `sys_dept`            TO `dept`,
--rollback     `sys_position`        TO `position`,
--rollback     `sys_post`            TO `post`,
--rollback     `sys_post_role`       TO `post_role`,
--rollback     `sys_role`            TO `role`,
--rollback     `sys_role_perm`       TO `role_perm`,
--rollback     `sys_tenant`          TO `tenant`,
--rollback     `sys_user`            TO `user`,
--rollback     `sys_user_extra_role` TO `user_extra_role`,
--rollback     `sys_user_post`       TO `user_post`,
--rollback     `sys_dict_type`       TO `dict_type`,
--rollback     `sys_dict_item`       TO `dict_item`,
--rollback     `sys_permission`      TO `permission`;
