# DB Design Constraints

[中文](./DB_Spec_Constraint.zh.md)

## Time Zone

The database should preferably use the `UTC` time zone
Regardless of which time zone the database uses, the time zone specified in the JDBC connection parameters must match that of the database, because the commonly used `datetime` data type does not carry a time zone;
instead, it stores the time as a string. When writing a time to the database, the time is converted using the time zone specified in JDBC, and the resulting time string is finally stored in the database

## Character Set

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
COMMENT='User table';
```

### Character Set

Use `utf8mb4` uniformly as the character set. This means that `utf8mb4` is MySQL's implementation of the standard UTF-8 character set, where `mb4` stands for `most bytes 4`. The old `utf8` character set
can store at most 3 bytes, so some emoji and special symbols cannot be stored

### Collation

Use `utf8mb4_unicode_ci` uniformly for collation: standard Unicode collation, cross-language friendly, and case-insensitive


## Common Fields

| Field           | Type       | Required | Description                             |
| --------------- | ---------- | -------- | --------------------------------------- |
| `id`            | `BIGINT`   | Yes      | Auto-increment primary key              |
| `created_by`    | `BIGINT`   | Yes      | Creator ID, usually a user ID           |
| `updated_by`    | `BIGINT`   | Yes      | Updater ID, usually a user ID           |
| `created_at`    | `DATETIME` | Yes      | Creation time                           |
| `updated_at`    | `DATETIME` | Yes      | Update time                             |