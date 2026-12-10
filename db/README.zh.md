# 执行变更

[English](README.md)
数据库连接信息放在 `.env.dev` 里面，进入到对应项目的目录下

```bash
# 先给当前版本打 tag
 dotenv -f .env.dev run liquibase tag 0.1 

# 执行变更 SQL
 dotenv -f .env.dev run liquibase update
```

# 回滚

```bash
# 查看回滚 SQL
dotenv -f .env.dev run liquibase rollback-sql 0.1

# 执行回滚
dotenv -f .env.dev run liquibase rollback 0.1
```

# 修改数据 SQL 的书写

1. 创建备份表到库 `liquibase_backup`, 表名：源库名 + 表名 + 原版本
   ```sql
    DROP TABLE  IF EXISTS liquibase_backup.liquibase_rollback_test_company_0_1;
    CREATE TABLE liquibase_backup.liquibase_rollback_test_company_0_1 (
    `id` int NOT NULL AUTO_INCREMENT,
    `name` varchar(50) NOT NULL,
    `address1` varchar(50) DEFAULT NULL,
    `address2` varchar(50) DEFAULT NULL,
    `city` varchar(30) DEFAULT NULL,
    PRIMARY KEY (`id`)
    ) ENGINE=InnoDB AUTO_INCREMENT=1 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
   ```
2. 备份数据到 `liquibase_backup`
    ```sql
    insert into liquibase_backup.liquibase_rollback_test_company_0_1 select * from liquibase_rollback_test.company where id = 1;
    ```
3. 变更 SQL
   ```sql
    delete from liquibase_rollback_test.company where id = 1;
   ```
4. 回滚 SQL，从备份库 `liquibase_backup` 将数据插入到源库
   ```sql
    --rollback insert into liquibase_rollback_test.company select * from liquibase_backup.liquibase_rollback_test_company_0_1 where id = 1;
   ```