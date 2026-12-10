# API 接口约束

[English](./API_Spec_Constraint.md)

## 数据交互通用格式

### Content-Type

没有特殊说明的，都是用 `application/json; charset=utf-8`

### 请求头

| 字段              | 类型     | 必填 | 说明                                  |
| ----------------- | -------- | ---- | ------------------------------------- |
| `X-Timezone`      | `String` | 是   | 时区, 参考 java.time.ZoneId           |
| `Accept-Language` | `String` | 是   | 语言, 参考 sun.util.locale.BaseLocale |

### 通用响应


| 字段           | 类型      | 必填 | 说明                                             |
| -------------- | --------- | ---- | ------------------------------------------------ |
| `success`      | `Boolean` | 是   | 当前请求是否成功                                 |
| `data`         | `Object`  | 否   | 响应数据                                         |
| `errorCode`    | `String`  | 否   | 需要前端特殊处理的情况下会返回，一般错误不会返回 |
| `errorMessage` | `String`  | 否   | 错误信息，一般错误的情况下会返回                 |


### 分页基础参数

#### 分页请求

| 字段   | 类型  | 必填 | 说明                |
| ------ | ----- | ---- | ------------------- |
| `page` | `Int` | 是   | 当前页码，从 1 开始 |
| `size` | `Int` | 是   | 每页大小， 默认 10  |


#### 分页响应

| 字段    | 类型           | 必填 | 说明                                        |
| ------- | -------------- | ---- | ------------------------------------------- |
| `list`  | `List<Object>` | 是   | 业务数据列表                                |
| `page`  | `Int`          | 是   | 当前页码，从 1 开始                         |
| `size`  | `Int`          | 是   | 每页大小， 默认 10                          |
| `total` | `Long`         | 是   | 总数，在返回给前端时这个值会序列化成 String |


## 数据格式处理

### 时间格式

请求和响应的时间格式使用标准的 ISO 时间格式 `'2011-12-03T10:15:30+01:00'` 
后端接收时间和响应时间字段的时候统一用 `java.util.Date`

### Long 类型转换

后端用的 Long 类型在返回给前端时会序列化成字符串

## 业务对象通用字段

一般情况下业务领域对象都会有一些通用字段

| 字段              | 类型     | 必填 | 说明                                        |
|-----------------| -------- | ---- | ------------------------------------------- |
| `id`            | `Long`   | 是   | 自增主键                                    |
| `createdBy`     | `Long`   | 是   | 创建人 ID，这个通常是某个用户 ID            |
| `createdByName` | `String` | 是   | 创建人用户名，根据  `createBy` 查询用户得来 |
| `updatedBy`     | `Long`   | 是   | 更新人 ID，这个通常是某个用户 ID            |
| `updatedByName` | `String` | 是   | 更新人用户名，根据  `updateBy` 查询用户得来 |
| `createdAt`     | `Date`   | 是   | 创建时间                                    |
| `updatedAt`     | `Date`   | 是   | 更新时间                                    |


`createdByName`, `updatedByName` 在返回给前端时可以由框架自动填充，如果需要保留历史记录，那么需要在业务表里面冗余对应的字段。
历史记录的应用，通常是用作审计

`createdTime`, `updatedTime` 在插入和更新时可以由框架自动填充，不需要在创建表时设置默认值和更新值



# 前端响应通用处理

## 状态 200

1. 判断 `success`，成功则继续后续处理
2. 失败
   - 一般业务，直接展示 `errorMessage`
   - 特殊业务，根据 `errorCode` 做特殊处理

## 状态 401

1. 重定向到登录接口

# CRUD 接口路径设计

后端 API 统一带 `/api` 前缀

## 分页查询

以复数形式进行查询，如 `GET /api/users`

## 详情查询

通过路径参数传递 ID，如 `GET /api/user/:id`

## 创建

POST 提交，如 `POST /api/user`

## 更新

PUT 提交，如 `PUT /api/user/:id`

## 删除

DELETE 提交，如 `DELETE /api/user/:id`


# 接口文档

> 接口文档应包含以下部分

- 接口描述：简单介绍当前接口的作用
- Endpoint：`DELETE /api/user/:id`
- 请求
  - 传参方式
  - 字段说明
  - 示例
- 响应
  - 字段说明
  - 示例
- 请求失败的情况

## 示例

### 2.3 创建用户

> 新建一个用户。

- Endpoint : `POST /api/user`

- 请求

| 字段       | 类型     | 必填 | 说明       |
| ---------- | -------- | ---- | ---------- |
| `username` | `String` | 是   | 用户名唯一 |
| `email`    | `String` | 是   | 邮箱       |
| `phone`    | `String` | 否   | 手机号     |
| `password` | `String` | 是   | 密码       |

> 示例
> ```http
> ### 创建用户
> @host = http://auth.tflow.com
>
> POST {{host}}/api/user
> X-Timezone: Asia/Shanghai
> Accept-Language: zh-CN
>
> {
>   "username": "newuser",
>   "email": "newuser@tflow.local",
>   "phone": "13800138001",
>   "password": "123456"
> }
> ```

- 响应

| 字段         | 类型         | 必填 | 说明     |
| ------------ | ------------ | ---- | -------- |
| `success`    | `Boolean`    | 是   | 是否成功 |
| `data`       | `Object`     | 是   | 响应数据 |
| `data.list`  | `List<User>` | 是   | 用户列表 |
| `data.page`  | `Int`        | 是   | 当前页码 |
| `data.size`  | `Int`        | 是   | 每页大小 |
| `data.total` | `Long`       | 是   | 总数     |

**`User` 字段**：

| 字段           | 类型     | 必填 | 说明                |
| -------------- | -------- | ---- | ------------------- |
| `id`           | `Long`   | 是   | 用户主键            |
| `username`     | `String` | 是   | 用户名              |
| `email`        | `String` | 是   | 邮箱                |
| `phone`        | `String` | 否   | 手机号              |
| `status`       | `Int`    | 是   | `0` 禁用 / `1` 启用 |
| `createBy`     | `Long`   | 是   | 创建人 id           |
| `createByName` | `String` | 是   | 创建人用户名        |
| `updateBy`     | `Long`   | 是   | 更新人 id           |
| `updateByName` | `String` | 是   | 更新人用户名        |
| `createTime`   | `Date`   | 是   | 创建时间            |
| `updateTime`   | `Date`   | 是   | 更新时间            |

> 示例
> ```json
> {
>   "success": true,
>   "data": {
>     "id": 6,
>     "username": "newuser",
>     "email": "newuser@tflow.local",
>     "phone": "13800138001",
>     "status": 1,
>     "createBy": 1,
>     "createByName": "admin",
>     "updateBy": 1,
>     "updateByName": "admin",
>     "createTime": "2026-08-05T10:00:00+08:00",
>     "updateTime": "2026-08-05T10:00:00+08:00"
>   }
> }
> ```

- 失败

| `errorCode` | `errorMessage`       |
| ----------- | -------------------- |
| null        | 用户名和邮箱不能为空 |
| null        | 用户名已存在         |