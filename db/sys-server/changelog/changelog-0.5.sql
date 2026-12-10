--liquibase formatted sql

--changeset abel:202611181600-1 labels:position-no-dept context:position-no-dept
--comment: 职务不再挂部门 —— 去掉 position.dept_id 列（外键、索引一起）

ALTER TABLE sys_server.position DROP FOREIGN KEY position_ibfk_1;

DROP INDEX dept_id ON sys_server.position;

ALTER TABLE sys_server.position DROP COLUMN `dept_id`;

--rollback ALTER TABLE sys_server.position ADD COLUMN `dept_id` BIGINT NULL COMMENT '所属部门';

--rollback CREATE INDEX dept_id ON sys_server.position (dept_id);

--rollback ALTER TABLE sys_server.position ADD CONSTRAINT position_ibfk_1 FOREIGN KEY (dept_id) REFERENCES sys_server.dept (id);
