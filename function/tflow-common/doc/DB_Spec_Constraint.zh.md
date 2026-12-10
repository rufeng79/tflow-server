# DB 设计约束

[English](./DB_Spec_Constraint.md)

## 时区

数据库最好能使用 `UTC` 时区
不管数据库使用什么时区，JDBC 在指定连接参数时，使用的时区一定要和数据库一致，因为常用的 `datetime` 数据类型是不带时区的，
而是存的时间的字符串，在像数据库写入时间时，会用 JDBC 上指定的时区对时间做转换，最终生成时间字符串存到数据库

## 字符集

```sql
CREATE DATABASE demo
DEFAULT CHARACTER SET utf8mb4
DEFAULT COLLATE utf8mb4_unicode_ci;

CREATE TABLE user (
  id INT PRIMARY KEY,
  nickname VARCHAR(64)
) ENGINE=InnoDB
DEFAULT CHARSET=utf8mb4
COLLATE=utf8mb4_unicode_ci
COMMENT='用户表';
```

### 字符集

字符集统一使用 `utf8mb4`, 代表意思是，`utf8mb4` 是 MySQL 实现的标准 UTF-8 字符集，`mb4` 代表 `most bytes 4`，老的 `utf8` 字符集
最多只能存 3 个字节，所以一些 emoji 和特殊符号不能存储

### 排序

排序统一使用 `utf8mb4_unicode_ci`, 标准 Unicode 排序，跨语言友好，大小写不敏感


## 通用字段

| 字段           | 类型       | 必填 | 说明                             |
|--------------| ---------- | ---- | -------------------------------- |
| `id`         | `BIGINT`   | 是   | 自增主键                         |
| `created_by` | `BIGINT`   | 是   | 创建人 ID，这个通常是某个用户 ID |
| `updated_by` | `BIGINT`   | 是   | 更新人 ID，这个通常是某个用户 ID |
| `created_at` | `DATETIME` | 是   | 创建时间                         |
| `updated_at` | `DATETIME` | 是   | 更新时间                         |