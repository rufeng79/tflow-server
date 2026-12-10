# API Interface Constraints

[中文](./API_Spec_Constraint.zh.md)

## Common Data Exchange Format

### Content-Type

Unless otherwise specified, `application/json; charset=utf-8` is used

### Request Headers

| Field              | Type     | Required | Description                               |
| ------------------ | -------- | -------- | ----------------------------------------- |
| `X-Timezone`       | `String` | Yes      | Time zone, refer to java.time.ZoneId      |
| `Accept-Language`  | `String` | Yes      | Language, refer to sun.util.locale.BaseLocale |

### Common Response


| Field           | Type      | Required | Description                                                          |
| --------------- | --------- | -------- | -------------------------------------------------------------------- |
| `success`       | `Boolean` | Yes      | Whether the current request succeeded                                |
| `data`          | `Object`  | No       | Response data                                                        |
| `errorCode`     | `String`  | No       | Returned when the frontend needs special handling; not returned for general errors |
| `errorMessage`  | `String`  | No       | Error message, returned in the case of general errors                |


### Basic Pagination Parameters

#### Pagination Request

| Field   | Type  | Required | Description                          |
| ------- | ----- | -------- | ------------------------------------ |
| `page`  | `Int` | Yes      | Current page number, starting from 1 |
| `size`  | `Int` | Yes      | Page size, default 10                |


#### Pagination Response

| Field    | Type           | Required | Description                                                       |
| -------- | -------------- | -------- | ----------------------------------------------------------------- |
| `list`   | `List<Object>` | Yes      | Business data list                                                |
| `page`   | `Int`          | Yes      | Current page number, starting from 1                              |
| `size`   | `Int`          | Yes      | Page size, default 10                                             |
| `total`  | `Long`         | Yes      | Total count; this value is serialized as a String when returned to the frontend |


## Data Format Handling

### Time Format

Request and response times use the standard ISO time format `'2011-12-03T10:15:30+01:00'` 
The backend uniformly uses `java.util.Date` when receiving time inputs and returning time fields

### Long Type Conversion

`Long` values used by the backend are serialized as strings when returned to the frontend

## Common Fields of Business Objects

In general, business domain objects have some common fields

| Field              | Type     | Required | Description                                                |
| ------------------ | -------- | -------- | ---------------------------------------------------------- |
| `id`               | `Long`   | Yes      | Auto-increment primary key                                 |
| `createdBy`        | `Long`   | Yes      | Creator ID, usually a user ID                              |
| `createdByName`    | `String` | Yes      | Creator username, obtained by querying the user by `createBy`  |
| `updatedBy`        | `Long`   | Yes      | Updater ID, usually a user ID                              |
| `updatedByName`    | `String` | Yes      | Updater username, obtained by querying the user by `updateBy`  |
| `createdAt`        | `Date`   | Yes      | Creation time                                              |
| `updatedAt`        | `Date`   | Yes      | Update time                                                |


`createdByName` and `updatedByName` can be automatically populated by the framework when returned to the frontend. If historical records need to be preserved, the corresponding fields must be denormalized in the business table.
Historical records are typically used for auditing

`createdTime` and `updatedTime` can be automatically populated by the framework on insert and update; there is no need to set default values or update values when creating the table



# Common Frontend Response Handling

## Status 200

1. Check `success`; if successful, continue with subsequent processing
2. Failure
   - General business: display `errorMessage` directly
   - Special business: perform special handling based on `errorCode`

## Status 401

1. Redirect to the login endpoint

# CRUD Endpoint Path Design

Backend APIs all use the `/api` prefix

## Pagination Query

Query using the plural form, e.g. `GET /api/users`

## Detail Query

Pass the ID as a path parameter, e.g. `GET /api/user/:id`

## Create

Submit with POST, e.g. `POST /api/user`

## Update

Submit with PUT, e.g. `PUT /api/user/:id`

## Delete

Submit with DELETE, e.g. `DELETE /api/user/:id`


# API Documentation

> API documentation should include the following sections

- API description: briefly introduce the purpose of the current endpoint
- Endpoint: `DELETE /api/user/:id`
- Request
  - Parameter passing method
  - Field descriptions
  - Example
- Response
  - Field descriptions
  - Example
- Request failure cases

## Example

### 2.3 Create User

> Create a new user.

- Endpoint : `POST /api/user`

- Request

| Field       | Type     | Required | Description               |
| ----------- | -------- | -------- | ------------------------- |
| `username`  | `String` | Yes      | Username must be unique   |
| `email`     | `String` | Yes      | Email                     |
| `phone`     | `String` | No       | Phone number              |
| `password`  | `String` | Yes      | Password                  |

> Example
> ```http
> ### Create User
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

- Response

| Field          | Type         | Required | Description            |
| -------------- | ------------ | -------- | ---------------------- |
| `success`      | `Boolean`    | Yes      | Whether successful     |
| `data`         | `Object`     | Yes      | Response data          |
| `data.list`    | `List<User>` | Yes      | User list              |
| `data.page`    | `Int`        | Yes      | Current page number    |
| `data.size`    | `Int`        | Yes      | Page size              |
| `data.total`   | `Long`       | Yes      | Total count            |

**`User` fields**:

| Field           | Type     | Required | Description             |
| --------------- | -------- | -------- | ----------------------- |
| `id`            | `Long`   | Yes      | User primary key        |
| `username`      | `String` | Yes      | Username                |
| `email`         | `String` | Yes      | Email                   |
| `phone`         | `String` | No       | Phone number            |
| `status`        | `Int`    | Yes      | `0` disabled / `1` enabled |
| `createBy`      | `Long`   | Yes      | Creator id              |
| `createByName`  | `String` | Yes      | Creator username        |
| `updateBy`      | `Long`   | Yes      | Updater id              |
| `updateByName`  | `String` | Yes      | Updater username        |
| `createTime`    | `Date`   | Yes      | Creation time           |
| `updateTime`    | `Date`   | Yes      | Update time             |

> Example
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

- Failure

| `errorCode` | `errorMessage`                |
| ----------- | ----------------------------- |
| null        | Username and email must not be blank |
| null        | Username already exists       |