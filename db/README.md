# Applying Changes

[中文](README.zh.md)
Database connection information is stored in `.env.dev`; navigate into the corresponding project directory first.

```bash
# Tag the current version first
 dotenv -f .env.dev run liquibase tag 0.1 

# Apply the change SQL
 dotenv -f .env.dev run liquibase update
```

# Rollback

```bash
# Preview the rollback SQL
dotenv -f .env.dev run liquibase rollback-sql 0.1

# Perform the rollback
dotenv -f .env.dev run liquibase rollback 0.1
```

# Writing Data-Modification SQL

1. Create a backup table in the `liquibase_backup` database; table name: source database name + table name + original version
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
2. Back up the data to `liquibase_backup`
    ```sql
    insert into liquibase_backup.liquibase_rollback_test_company_0_1 select * from liquibase_rollback_test.company where id = 1;
    ```
3. Change SQL
   ```sql
    delete from liquibase_rollback_test.company where id = 1;
   ```
4. Rollback SQL: insert the data from the backup database `liquibase_backup` back into the source database
   ```sql
    --rollback insert into liquibase_rollback_test.company select * from liquibase_backup.liquibase_rollback_test_company_0_1 where id = 1;
   ```
