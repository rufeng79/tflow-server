# Result 统一 API 响应结构

## 📋 类基本信息

| 项目 | 内容 |
|---|---|
| 全限定类名 | `com.tflow.function.common.struct.Result<T>` |
| 类型 | 泛型类 `<T>` |
| 实现接口 | `Serializable` |
| 序列化版本 UID | `1L` |
| JSON 序列化策略 | `@JsonInclude(JsonInclude.Include.NON_NULL)`（字段为 null 时不序列化） |
| 所在模块 | `tflow-common` |
| 作用 | 项目中统一的 API 响应包装结构 |

---

## 🔧 Jackson 序列化规则

### 类级别注解

| 注解 | 位置 | 作用 |
|---|---|---|
| `@JsonInclude(JsonInclude.Include.NON_NULL)` | 类级别 | 值为 null 的字段不参与 JSON 序列化（输出中不会出现 `"field": null`） |

### 默认序列化规则（Jackson 内建行为）

| 规则项 | 默认行为 | 对 Result 的影响 |
|---|---|---|
| 字段命名 | 直接使用 Java 字段名（驼峰） | success / data / errorCode / errorMessage 与 JSON 字段完全一致，无需额外映射 |
| Getter 识别 | 遵循 JavaBean 规范 | `isSuccess()` → `success`，`getData()` → `data` 等 |
| Setter 识别 | 遵循 JavaBean 规范 | 用于反序列化时填充字段 |
| 字段可见性 | private 字段默认不直接参与序列化 | 必须通过 public getter 暴露 |
| 布尔类型 getter | 优先识别 `isXxx()`，其次 `getXxx()` | `isSuccess()` 正确映射为 `success` |
| 泛型类型 T | 编译期泛型，运行时擦除 | 序列化时携带类型信息，反序列化需显式指定 |
| 未知字段 | 忽略（不抛异常） | 反序列化时多余字段被静默丢弃 |
| 空对象校验 | 不强制 | `{}` 也能反序列化为 `Result(success=false)` |

### 字段 → JSON 映射表

| Java 字段 | 类型 | Getter 方法 | JSON 字段 | 值为 null 时输出？ |
|---|---|---|---|---|
| `success` | `boolean` | `isSuccess()` | `success` | ❌ 否（非 null，但 NON_NULL 也无关） |
| `data` | `T` | `getData()` | `data` | ❌ 否（受 NON_NULL 约束） |
| `errorCode` | `String` | `getErrorCode()` | `errorCode` | ❌ 否（受 NON_NULL 约束） |
| `errorMessage` | `String` | `getErrorMessage()` | `errorMessage` | ❌ 否（受 NON_NULL 约束） |

### 序列化输出示例

| 输入代码 | 实际 JSON 输出 |
|---|---|
| `Result.ok()` | `{"success":true}` |
| `Result.ok(user)` | `{"success":true,"data":{...}}` |
| `Result.error()` | `{"success":false}` |
| `Result.error("用户不存在")` | `{"success":false,"errorMessage":"用户不存在"}` |
| `Result.error("USER_NOT_FOUND", "用户不存在")` | `{"success":false,"errorCode":"USER_NOT_FOUND","errorMessage":"用户不存在"}` |
| `Result.builder().success(false).errorCode("E001").build()` | `{"success":false,"errorCode":"E001"}` |

### 反序列化规则

| 规则项 | 说明 |
|---|---|
| 实例化方式 | Jackson 调用无参构造器 `Result()`，再通过 setter 注入字段 |
| 可用 setter | `setSuccess` / `setData` / `setErrorCode` / `setErrorMessage` |
| 必需字段 | 无强制必填；`success` 缺省为 `false`，引用类型缺省为 `null` |
| 泛型 T | 需通过 `TypeReference` 或 `JavaType` 显式指定，如 `new TypeReference<Result<User>>(){}` |
| 大小写敏感性 | 字段名严格匹配大小写 |

### 反序列化示例

```java
// JSON: {"success":true,"data":{"id":1,"name":"tom"}}
Result<User> r = objectMapper.readValue(json, new TypeReference<Result<User>>() {});
```

---

## 🔢 Long 与 Date 类型的序列化规则

> Result 类本身的字段不直接涉及 Long / Date，但 `data` 字段是泛型 `T`，当 T 中包含 Long / Date 类型字段时，会应用项目自定义的全局 Jackson 模块。  
> 全局配置位于 `com.tflow.web.config.WebConfig#jsonMapperBuilderCustomizer()`，注册了两个模块：`DateTimeModule`、`LongModule`。

### Long 类型规则

#### Jackson 默认行为

| 行为 | 说明 |
|---|---|
| 默认序列化 | 序列化为 JSON **数字**（number） |
| 默认反序列化 | 从 JSON 数字读取 |
| 潜在问题 | 前端 JavaScript Number 最大安全整数为 `2^53 - 1`（约 9e15），超出后会丢失精度 |

#### 项目自定义规则（`LongModule`）

| 配置项 | 行为 |
|---|---|
| 类全名 | `com.tflow.function.common.jackson.module.LongModule` |
| 注册位置 | `WebConfig#jsonMapperBuilderCustomizer()` |
| 序列化器 | `ToStringSerializer.instance`（输出字符串） |
| 覆盖类型 | `java.lang.Long`（包装类）、`java.lang.Long.TYPE`（long 基本类型） |
| 序列化结果 | JSON **字符串**，例如 `"1700000000000"` |
| 反序列化 | 沿用 Jackson 默认，从字符串读取数字 |
| 触发场景 | 所有继承 `WebConfig` 的服务，Result 包装的 `data` 中只要字段类型是 `Long` / `long` 都会生效 |

#### Long 字段示例

| 输入字段值 | 默认 Jackson 输出 | 项目当前输出 |
|---|---|---|
| `Long id = 1L` | `{"id":1}` | `{"id":"1"}` |
| `Long ts = 1700000000000L` | `{"ts":1700000000000}` | `{"ts":"1700000000000"}` |
| `Long snowflakeId = 701234567890123456L` | 精度丢失风险 | `{"id":"701234567890123456"}` |

#### Long 注意事项

| 注意项 | 说明 |
|---|---|
| 数据库 ID 字段 | 主键如雪花 ID、长整型业务编号一律以字符串形式返回，避免前端精度丢失 |
| 前端处理 | 前端需按字符串解析，再自行 `BigInt` 或 `Number()` 转换 |
| 计算场景 | 字符串形式的 Long 不能直接做算术运算，需先 `parseInt` / `parseLong` |
| 序列化配置位置 | 全局生效，无需在 DTO 上加 `@JsonFormat` 或 `@JsonSerialize` |

---

### Date 类型规则

#### Jackson 默认行为

| 行为 | 说明 |
|---|---|
| 默认序列化 | 序列化为 long 时间戳（毫秒），例如 `1700000000000` |
| 默认反序列化 | 支持从 long 时间戳或字符串读取 |
| 时区处理 | 使用 JVM 默认时区，易出现 8 小时偏差 |
| Java 8 时间类型 | 默认不支持 `LocalDateTime` / `ZonedDateTime` 等，需额外注册 `JavaTimeModule` |

#### 项目自定义规则（`DateTimeModule`）

| 配置项 | 行为 |
|---|---|
| 类全名 | `com.tflow.function.common.jackson.module.DateTimeModule` |
| 注册位置 | `WebConfig#jsonMapperBuilderCustomizer()` |
| 序列化器 | `DateWithZoneSerializer` |
| 反序列化器 | `DateWithZoneDeserializer` |
| 覆盖类型 | `java.util.Date`（仅 Date，不含 LocalDateTime 等 Java 8 时间类型） |

**Date 序列化（`DateWithZoneSerializer`）：**

| 步骤 | 行为 |
|---|---|
| 取时区 | 优先从 `LocaleZoneContext.getZone()` 取请求上下文时区；为空时 fallback 为 UTC（`ZoneOffset.UTC`） |
| 格式 | `DateTimeFormatter.ISO_OFFSET_DATE_TIME` |
| 输出形式 | JSON 字符串，带时区偏移，例如 `"2024-01-15T10:15:30+08:00"`、`"2024-01-15T02:15:30Z"` |
| null 处理 | 写入 JSON `null`（但因 Result 类上的 `@JsonInclude(NON_NULL)`，外层字段为 null 时不会出现） |

**Date 反序列化（`DateWithZoneDeserializer`）：**

| 步骤 | 行为 |
|---|---|
| 解析格式 | 必须是 `ISO_OFFSET_DATE_TIME`，例如 `2024-01-15T10:15:30+08:00` 或 `...Z` |
| 空值处理 | 空字符串 / 空白字符串 → 返回 `null` |
| 转换方式 | `ZonedDateTime.parse` → `Date.from(zdt.toInstant())` |
| 异常行为 | 格式不匹配会抛 `JacksonException` |

#### Date 字段示例

| 输入字段值（默认 UTC） | 默认 Jackson 输出 | 项目当前输出 |
|---|---|---|
| `new Date(1700000000000L)` | `1700000000000` | `"2023-11-14T22:13:30Z"` |
| 同上，请求时区为 `+08:00` | `1700000000000`（取决于 JVM 时区） | `"2023-11-15T06:13:30+08:00"` |
| `null` | `null` | `null`（被 `@JsonInclude(NON_NULL)` 过滤） |

#### Date 注意事项

| 注意项 | 说明 |
|---|---|
| 时区一致性 | 前端展示需注意时区偏移，序列化时已带上 `+08:00` 或 `Z` 后缀 |
| Java 8 时间类型 | `LocalDateTime` / `LocalDate` / `Instant` 等**不在**当前 `DateTimeModule` 覆盖范围内，需另注册 `JavaTimeModule` 才能正常使用 |
| 格式严格性 | 反序列化严格要求 ISO_OFFSET_DATE_TIME，纯 `"yyyy-MM-dd HH:mm:ss"` 格式会解析失败 |
| 时间戳字符串 | 不接受纯数字时间戳字符串（如 `"1700000000000"`）作为 Date 输入 |
| 上下文时区 | `LocaleZoneContext.getZone()` 由 `HeaderLocaleAndZoneResolver` 根据请求头设置 |

---

## 📦 字段属性（Properties）

| 字段名 | 类型 | 说明 | 备注 |
|---|---|---|---|
| `success` | `boolean` | 请求是否成功 | 必填 |
| `data` | `T` | 响应数据 | 成功时填充，泛型 |
| `errorCode` | `String` | 错误码 | 非成功响应时填充 |
| `errorMessage` | `String` | 错误信息，展示给用户 | 非成功响应时填充 |

---

## 🔨 构造方法（Constructors）

| 构造方法 | 参数 | 说明 |
|---|---|---|
| `Result()` | 无 | 无参构造 |
| `Result(boolean success, T data, String errorCode, String errorMessage)` | success / data / errorCode / errorMessage | 全参构造 |

---

## ⚡ 静态工厂方法（Static Factory）

| 方法签名 | 返回值 | 用途 | success | data | errorCode | errorMessage |
|---|---|---|---|---|---|---|
| `ok()` | `Result<T>` | 构建成功响应（无数据） | `true` | `null` | `null` | `null` |
| `ok(T data)` | `Result<T>` | 构建成功响应（带数据） | `true` | `data` | `null` | `null` |
| `error()` | `Result<T>` | 构建错误响应（无错误信息） | `false` | `null` | `null` | `null` |
| `error(String errorMessage)` | `Result<T>` | 构建错误响应（带错误信息） | `false` | `null` | `null` | `errorMessage` |
| `error(String errorCode, String errorMessage)` | `Result<T>` | 构建错误响应（带错误码和信息） | `false` | `null` | `errorCode` | `errorMessage` |
| `builder()` | `Builder<T>` | 创建 Builder | — | — | — | — |
| `builder(Result<T> copy)` | `Builder<T>` | 基于已有 Result 创建 Builder | — | — | — | — |

---

## 🧱 Builder 模式（Builder<T>）

| 方法 | 参数 | 返回值 | 作用 |
|---|---|---|---|
| `success(boolean success)` | success | `Builder<T>` | 设置 success 字段 |
| `data(T data)` | data | `Builder<T>` | 设置 data 字段 |
| `errorCode(String errorCode)` | errorCode | `Builder<T>` | 设置 errorCode 字段 |
| `errorMessage(String errorMessage)` | errorMessage | `Builder<T>` | 设置 errorMessage 字段 |
| `build()` | 无 | `Result<T>` | 构建 Result 实例 |

**Builder 字段（与 Result 保持一致）：**

| 字段 | 类型 |
|---|---|
| `success` | `boolean` |
| `data` | `T` |
| `errorCode` | `String` |
| `errorMessage` | `String` |

---

## 🔍 Getter / Setter

| 属性 | Getter | Setter |
|---|---|---|
| `success` | `boolean isSuccess()` | `void setSuccess(boolean success)` |
| `data` | `T getData()` | `void setData(T data)` |
| `errorCode` | `String getErrorCode()` | `void setErrorCode(String errorCode)` |
| `errorMessage` | `String getErrorMessage()` | `void setErrorMessage(String errorMessage)` |

---

## 💡 使用示例

| 场景 | 代码 |
|---|---|
| 成功（无数据） | `Result.ok()` |
| 成功（带数据） | `Result.ok(userList)` |
| 错误（仅提示） | `Result.error("用户不存在")` |
| 错误（带错误码） | `Result.error("USER_NOT_FOUND", "用户不存在")` |
| 链式 Builder | `Result.builder().success(true).data(obj).build()` |

---

# PageRequest 分页请求

## 📋 类基本信息

| 项目 | 内容 |
|---|---|
| 全限定类名 | `com.tflow.function.common.struct.PageRequest` |
| 类型 | 普通类（非泛型） |
| 实现接口 | `Serializable` |
| 序列化版本 UID | `1L` |
| 所在模块 | `tflow-common` |
| 作用 | 封装分页查询请求参数（页码、每页条数） |

---

## 📦 字段属性（Properties）

| 字段名 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `page` | `int` | `1` | 页码，从 **1** 开始 |
| `size` | `int` | `10` | 每页条数 |

---

## 🔨 构造方法（Constructors）

| 构造方法 | 参数 | 说明 |
|---|---|---|
| `PageRequest()` | 无 | 无参构造，使用默认值 `page=1`、`size=10` |
| `PageRequest(int page, int size)` | page / size | 全参构造 |

---

## 🔍 Getter / Setter

| 属性 | Getter | Setter |
|---|---|---|
| `page` | `int getPage()` | `void setPage(int page)` |
| `size` | `int getSize()` | `void setSize(int size)` |

---

## 💡 使用示例

| 场景 | 代码 |
|---|---|
| 默认请求（第 1 页，10 条） | `new PageRequest()` |
| 指定页码和大小 | `new PageRequest(2, 20)` |
| 通过 Setter 构造 | `new PageRequest(); req.setPage(3); req.setSize(15);` |
| 配合 Result 返回 | `Result.ok(new PageResponse<>(list, req.getPage(), req.getSize(), total))` |

---

## ⚠️ 注意事项

| 注意项 | 说明 |
|---|---|
| `page` 从 1 开始 | 数据库查询时需做 `OFFSET (page - 1) * size` 的转换 |
| 字段为基本类型 | Jackson 序列化时不会出现 null；即使前端没传，默认值也会输出 |
| 无效参数 | 当前类未做边界校验，建议在 Service 层或 Controller 层校验 `page >= 1`、`size > 0` |
| 边界溢出 | `size` 过大可能导致 SQL 性能问题或数据库限制（如 MySQL `LIMIT` 上限），需自行限制 |

---

# PageResponse 分页响应

## 📋 类基本信息

| 项目 | 内容 |
|---|---|
| 全限定类名 | `com.tflow.function.common.struct.PageResponse<T>` |
| 类型 | 泛型类 `<T>`（列表元素类型） |
| 实现接口 | `Serializable` |
| 序列化版本 UID | `1L` |
| 所在模块 | `tflow-common` |
| 作用 | 封装分页查询响应结果（列表 + 元数据） |

---

## 📦 字段属性（Properties）

| 字段名 | 类型 | 说明 | 备注 |
|---|---|---|---|
| `list` | `List<T>` | 数据列表 | 当前页数据 |
| `page` | `int` | 当前页码 | 与请求的 PageRequest.page 对应 |
| `size` | `int` | 每页条数 | 与请求的 PageRequest.size 对应 |
| `total` | `long` | 总条数 | 跨所有页的总记录数 |

---

## 🔨 构造方法（Constructors）

| 构造方法 | 参数 | 说明 |
|---|---|---|
| `PageResponse()` | 无 | 无参构造 |
| `PageResponse(List<T> list, int page, int size, long total)` | list / page / size / total | 全参构造 |

---

## 🔍 Getter / Setter

| 属性 | Getter | Setter |
|---|---|---|
| `list` | `List<T> getList()` | `void setList(List<T> list)` |
| `page` | `int getPage()` | `void setPage(int page)` |
| `size` | `int getSize()` | `void setSize(int size)` |
| `total` | `long getTotal()` | `void setTotal(long total)` |

---

## 💡 使用示例

| 场景 | 代码 |
|---|---|
| 标准构造 | `new PageResponse<>(userList, 1, 10, 235L)` |
| 通过 Setter 构造 | `PageResponse<User> r = new PageResponse<>(); r.setList(list); r.setTotal(total);` |
| 配合 Result 返回 | `Result.ok(new PageResponse<>(list, page, size, total))` |

---

## 📤 典型 JSON 输出示例

**输入：** `new PageResponse<>([user1, user2], 1, 10, 235L)`

**默认 Jackson 输出：**

```json
{
  "list": [
    { "id": "1", "name": "tom" },
    { "id": "2", "name": "jerry" }
  ],
  "page": 1,
  "size": 10,
  "total": 235
}
```

> 注：`User.id` 若为 `Long` 类型，会被项目全局 `LongModule` 序列化为字符串（见上文 Long 规则）。

---

## ⚠️ 注意事项

| 注意项 | 说明 |
|---|---|
| `list` 可能为 null | 当 `total > 0` 但 `list` 为空数组时，前端需兼容 `null` 与 `[]` 两种情况 |
| `total` 类型为 long | 序列化时按 Jackson 默认规则为数字；项目 `LongModule` 仅覆盖 `java.lang.Long` / `long` 包装类，不会转换 basic long 字段——但这里 `long` 走的是 `long.TYPE`，**已被项目 `LongModule` 覆盖**，实际输出为**字符串**，例如 `"total":"235"` |
| 总页数计算 | 前端可自行计算 `Math.ceil(total / size)`，本类未提供 `pages` 字段 |
| 无排序字段 | 排序条件需通过其他参数传递（如扩展 `OrderBy` 字段），当前类未内置 |
| 无泛型擦除 | 反序列化时需配合 `TypeReference<PageResponse<User>>` 指定 `T` 的具体类型 |

---

## 🔄 PageRequest 与 PageResponse 配合使用

| 流程 | 代码 |
|---|---|
| Controller 接收 | `@RequestBody PageRequest req` |
| Service 处理 | `List<T> list = mapper.selectPage((req.getPage()-1)*req.getSize(), req.getSize()); long total = mapper.count();` |
| Controller 返回 | `Result.ok(new PageResponse<>(list, req.getPage(), req.getSize(), total))` |

**完整返回 JSON 示意（包在 Result 中）：**

```json
{
  "success": true,
  "data": {
    "list": [...],
    "page": 1,
    "size": 10,
    "total": "235"
  }
}
```

| 字段层级 | 序列化规则 |
|---|---|
| `success` | 布尔，固定输出 |
| `data.list` | 数组，元素遵循其 DTO 的 Jackson 规则（Long → 字符串、Date → ISO_OFFSET_DATE_TIME） |
| `data.page` / `data.size` | int 数字 |
| `data.total` | long，被 `LongModule` 转为字符串 |

---

# 🌐 语言（Locale）与时区（TimeZone）的传递机制

> 本节描述 HTTP 请求进入系统后，**语言**与**时区**是如何被解析、传递、并被业务代码消费的全链路机制。  
> 该机制与上面 Date 序列化 / 异常信息国际化紧密耦合，是理解项目运行时行为的基础。

---

## 🧩 涉及的组件

| 组件 | 全限定类名 | 角色 |
|---|---|---|
| `LocaleZoneContext` | `com.tflow.function.common.zone.LocaleZoneContext` | 基于 `ThreadLocal` 的请求上下文，保存当前请求的 `ZoneId` 和 `Locale` |
| `HeaderLocaleAndZoneResolver` | `com.tflow.web.locale.HeaderLocaleAndZoneResolver` | Spring `LocaleContextResolver`，从请求头解析 Locale 与 TimeZone |
| `LocaleInterceptor` | `com.tflow.web.interceptor.LocaleInterceptor` | Spring 拦截器，将 Spring 上下文中的 Locale/TimeZone 拷贝到 `LocaleZoneContext` |
| `WebConfig` | `com.tflow.web.config.WebConfig` | 注册上述 Bean / 拦截器 / Jackson 模块 |
| `MessageSourceConfig` | `com.tflow.web.config.MessageSourceConfig` | 配置 i18n 资源文件加载（`i18n.messages`） |
| `DateWithZoneSerializer` | `com.tflow.function.common.jackson.ser.DateWithZoneSerializer` | 消费 `LocaleZoneContext.getZone()` 序列化 Date |
| `DateWithZoneDeserializer` | `com.tflow.function.common.jackson.deser.DateWithZoneDeserializer` | 解析 ISO_OFFSET_DATE_TIME 字符串为 Date |
| `StringToDateConverter` | `com.tflow.web.config.WebConfig$StringToDateConverter` | Spring MVC 表单 / URL 参数中的 String → Date 转换器 |
| `GlobalExceptionHandler` | `com.tflow.web.exception.GlobalExceptionHandler` | 消费 `LocaleZoneContext.getLocale()` 国际化错误信息 |

---

## 🔁 完整传递链路

```
┌──────────┐  HTTP Headers    ┌──────────────────────────┐
│  Client  │ ───────────────► │ HeaderLocaleAndZone      │
│ (前端)   │  Accept-Language │ Resolver                 │
│          │  X-Timezone      │ (Locale / TimeZone)  │
└──────────┘                  └────────┬─────────────────┘
                                        │ 存入 Spring LocaleContextHolder
                                        ▼
                              ┌──────────────────────┐
                              │ LocaleInterceptor    │
                              │ preHandle()          │
                              └────────┬─────────────┘
                                       │ 拷贝到 ThreadLocal
                                       ▼
                       ┌──────────────────────────────┐
                       │ LocaleZoneContext            │
                       │ (ThreadLocal<ZoneId,Locale>)│
                       └────────┬─────────────────────┘
                                │ 业务侧按需读取
        ┌───────────────────────┼─────────────────────────┐
        ▼                       ▼                         ▼
┌────────────────┐    ┌─────────────────────┐    ┌─────────────────────┐
│ Date           │    │ GlobalException     │    │ 业务代码            │
│ 序列化(写出JSON)│    │ Handler 国际化错误   │    │ LocaleZoneContext   │
│ 用 getZone()   │    │ 用 getLocale()      │    │ .getZone/getLocale  │
└────────────────┘    └─────────────────────┘    └─────────────────────┘
```

| 阶段 | 动作 |
|---|---|
| ① 请求进入 | Spring MVC 触发 `LocaleContextResolver.resolveLocaleContext()` |
| ② 解析请求头 | `HeaderLocaleAndZoneResolver.parse()` 读取 `Accept-Language` 与 `X-Timezone` |
| ③ 存入 Spring 上下文 | Locale / TimeZone 放入 `request` attribute 与 `LocaleContextHolder` |
| ④ 拦截器拷贝 | `LocaleInterceptor.preHandle()` 从 `LocaleContextHolder` 取值，写入 `LocaleZoneContext` |
| ⑤ 业务消费 | `Date` 序列化器、异常处理器、业务代码按需读取 |
| ⑥ 清理 | `LocaleInterceptor.afterCompletion()` 调用 `LocaleZoneContext.clearAll()` 防止线程池复用串数据 |

---

## 📥 请求头约定

| 请求头 | 必填 | 默认值 | 格式 | 示例 |
|---|---|---|---|---|
| `Accept-Language` | 否 | `Locale.ENGLISH` | 标准 HTTP 头 | `zh-CN`、`en-US`、`en` |
| `X-Timezone` | 否 | `UTC` | IANA 时区 ID | `Asia/Shanghai`、`UTC`、`America/New_York` |

| 注意项 | 说明 |
|---|---|
| `X-Timezone` 非法值 | `TimeZone.getTimeZone(invalid)` 不会抛异常，会回退为 GMT；前端需自行校验 |
| `X-Timezone` 为空字符串 | 同未传，按 UTC 处理 |
| `Accept-Language` 优先级 | Spring `AcceptHeaderLocaleResolver` 支持多语言按 q 值排序取最优匹配 |

---

## 🗃️ LocaleZoneContext API

> 类：`com.tflow.function.common.zone.LocaleZoneContext`  
> 基于 `ThreadLocal` 实现， **请求结束必须在 `afterCompletion` 中 `clearAll()`**，避免线程池复用导致数据串扰。

### 常量

| 常量 | 值 | 说明 |
|---|---|---|
| `TIME_ZONE_HEADER_NAME` | `"X-Timezone"` | 与 `HeaderLocaleAndZoneResolver` 中的常量保持一致（实际为各自定义的常量，但值相同） |

### 时区（Zone）相关

| 方法 | 签名 | 说明 |
|---|---|---|
| `setZone(ZoneId)` | `void` | 设置当前线程时区；传 `null` 等价于 `remove()` |
| `getZone()` | `ZoneId` | 获取当前线程时区，**未设置返回 `null`**（注意不是默认 Asia/Shanghai，注释已陈旧） |
| `clearZone()` | `void` | 移除当前线程时区 |
| `setZoneById(String)` | `void` | 便捷方法，字符串解析为 `ZoneId` 后设置；空串/blank 等价 clear |

### Locale 相关

| 方法 | 签名 | 说明 |
|---|---|---|
| `setLocale(Locale)` | `void` | 设置当前线程 Locale；传 `null` 等价于 `remove()` |
| `getLocale()` | `Locale` | 获取当前线程 Locale，未设置返回 `null` |
| `clearLocale()` | `void` | 移除当前线程 Locale |

### 清理

| 方法 | 签名 | 说明 |
|---|---|---|
| `clearAll()` | `void` | 同时清除 zone 与 locale（`afterCompletion` 调用） |

---

## 🔧 HeaderLocaleAndZoneResolver 行为

> 类：`com.tflow.web.locale.HeaderLocaleAndZoneResolver`  
> 实现 `LocaleContextResolver`，作为 `@Primary` 的 `LocaleResolver` Bean 被 Spring MVC 使用。

### 常量

| 常量 | 值 | 说明 |
|---|---|---|
| `LOCALE_REQUEST_ATTRIBUTE_NAME` | `"com.tflow.web.locale.HeaderLocaleAndZoneResolver.LOCALE"` | Locale 存放的 request attribute key |
| `TIME_ZONE_REQUEST_ATTRIBUTE_NAME` | `"com.tflow.web.locale.HeaderLocaleAndZoneResolver.TIME_ZONE"` | TimeZone 存放的 request attribute key |
| `TIME_ZONE_HEADER_NAME` | `"X-Timezone"` | 时区请求头 |

### 解析逻辑

| 输入 | 行为 |
|---|---|
| `Accept-Language` 头 | 由 `AcceptHeaderLocaleResolver` 解析，支持 q 值；无此头则返回默认 `Locale.ENGLISH`（构造时设置） |
| `X-Timezone` 头 | 非空 → `TimeZone.getTimeZone(tzId)`；为空 → `TimeZone.getTimeZone("UTC")` |
| 解析结果存放 | 同时写入 `request.setAttribute(...)` 与返回的 `TimeZoneAwareLocaleContext` |

### 注意事项

| 注意项 | 说明 |
|---|---|
| `setLocaleContext` 未实现 | `// todo 暂时空实现`，无法通过响应修改 Locale（不影响当前场景） |
| Locale 默认值 | 构造时硬编码 `Locale.ENGLISH`，**未走 Spring 配置**，需要改默认语言直接改源码 |

---

## 🪝 LocaleInterceptor 行为

> 类：`com.tflow.web.interceptor.LocaleInterceptor`  
> 通过 `WebConfig#addInterceptors` 注册为全局拦截器。

### 生命周期

| 钩子 | 动作 |
|---|---|
| `preHandle` | ① `Locale locale = LocaleContextHolder.getLocale()` ② `LocaleZoneContext.setLocale(locale)` ③ `TimeZone tz = LocaleContextHolder.getTimeZone()` ④ `LocaleZoneContext.setZone(tz.toZoneId())` |
| `afterCompletion` | 调用 `LocaleZoneContext.clearAll()` 清理 ThreadLocal |

### 注意事项

| 注意项 | 说明 |
|---|---|
| 拦截顺序 | 当前未显式指定 `order`，按 Spring 默认；如有多个拦截器需注意顺序 |
| 异常路径 | 即使 Controller 抛异常，`afterCompletion` 仍会执行清理（Spring 保证） |
| `LocaleContextHolder.getTimeZone()` 默认值 | 若 Resolver 未设置，Spring 默认返回 JVM 时区，**不会**自动回退 UTC（与 Resolver 中 `parse()` 的逻辑不同） |

---

## 📚 MessageSource 国际化配置

> 类：`com.tflow.web.config.MessageSourceConfig`  
> Spring `MessageSource` Bean，配置文件加载。

| 配置项 | 值 | 说明 |
|---|---|---|
| 实现类 | `ResourceBundleMessageSource` | 标准实现，资源文件加载后驻留内存 |
| `basenames` | `"i18n.messages"` | 资源文件前缀，从 classpath 加载 |
| `defaultEncoding` | `"UTF-8"` | 资源文件编码 |
| `setCacheSeconds` | 未设置 | 使用默认（缓存到 JVM 关闭） |

### 资源文件命名约定

| 文件名 | 用途 |
|---|---|
| `i18n/messages.properties` | 默认（兜底） |
| `i18n/messages_en.properties` | 英文 |
| `i18n/messages_zh.properties` | 中文 |
| `i18n/messages_zh_CN.properties` | 简体中文（中国） |

### 在业务中使用的示例

```java
// 通过 GlobalExceptionHandler 中的典型用法
Locale locale = LocaleZoneContext.getLocale();
String message = messageSource.getMessage("user.not.found", null, "User not found", locale);
```

---

## 🧪 StringToDateConverter（请求参数解析）

> 类：`com.tflow.web.config.WebConfig$StringToDateConverter`（私有静态内部类）  
> Spring `Converter<String, Date>`，在 `addFormatters` 中注册。

| 行为 | 说明 |
|---|---|
| 输入格式 | `DateTimeFormatter.ISO_OFFSET_DATE_TIME`，例如 `2011-12-03T10:15:30+01:00` |
| 输出 | `Date.from(zdt.toInstant())` |
| 不支持的格式 | `yyyy-MM-dd HH:mm:ss`、`yyyy-MM-dd` 等都会被 Spring 抛 `ConversionFailedException` |
| 触发场景 | `@RequestParam Date from`、表单提交的 `Date` 字段、URL 路径变量（不常见） |

| 注意项 | 说明 |
|---|---|
| 与 `@JsonFormat` 的区别 | `StringToDateConverter` 用于 URL / 表单参数；JSON body 中的 `Date` 字段走 `DateWithZoneDeserializer` |
| 反序列化时区 | 字符串携带的时区偏移会保留，最终转 UTC 存入 `Date` |

---

## 📤 业务侧消费场景一览

| 消费方 | 读取方法 | 用途 |
|---|---|---|
| `DateWithZoneSerializer` | `LocaleZoneContext.getZone()` | Date 字段序列化时使用的时区；为 null 时 fallback 为 `ZoneOffset.UTC` |
| `GlobalExceptionHandler` | `LocaleZoneContext.getLocale()` | 国际化校验错误信息、业务异常消息 |
| 业务 Service / Controller | 自由读取 | 例如按 Locale 加载不同文案、按 Zone 计算"今日"范围 |

### Date 序列化中的时区回退顺序

| 顺序 | 来源 | 行为 |
|---|---|---|
| ① | `LocaleZoneContext.getZone()` | 优先使用请求上下文时区 |
| ② | `ZoneOffset.UTC` | 上一步为 `null` 时的兜底 |
| ⚠️ 注意 | — | **与 `LocaleZoneResolver` 中的默认 `UTC` 一致**，因此只要经过拦截器链路，结果基本都来自请求头 |

### 异常信息国际化流程

```
Controller 抛 MethodArgumentNotValidException
    ↓
GlobalExceptionHandler.handleValidationException()
    ↓
Locale locale = LocaleZoneContext.getLocale()    // ← 从 ThreadLocal 取
    ↓
messageSource.getMessage(template, null, locale)
    ↓
返回 Result.error("VALIDATION_ERROR", localizedMessage)
```

---

## ⚠️ 重要陷阱与一致性约束

| 陷阱 | 说明 |
|---|---|
| **ThreadLocal 未清理** | 若新接入自定义拦截器或异步任务未调用 `LocaleZoneContext.clearAll()`，线程池复用时会出现"上一请求的 Locale 串到下一请求"的问题 |
| **异步上下文丢失** | `@Async` / `CompletableFuture` 等切换线程后，`ThreadLocal` 不会自动传递，需要手动拷贝或使用 `TaskDecorator` |
| **`getZone()` 返回 null** | 当前 `DateWithZoneSerializer` 已有 UTC fallback，但其他业务代码读取时**必须做 null 判断**，否则会 NPE |
| **`getLocale()` 返回 null** | 同上，未设置时返回 null，调用 `messageSource.getMessage` 会用默认 Locale（`Locale.getDefault()`，通常为 JVM 默认） |
| **请求头大小写** | HTTP 头名称大小写不敏感，但 `request.getHeader("X-Timezone")` 与 `request.getHeader("x-timezone")` 等价 |
| **时区合法性** | `TimeZone.getTimeZone("Foo/Bar")` 不会抛异常，会返回 GMT；前端应使用 IANA 时区 ID |
| **Locale 默认值分散** | `HeaderLocaleAndZoneResolver` 默认 `Locale.ENGLISH`；`DateWithZoneSerializer` 时区默认 UTC；二者是独立硬编码，未统一管理 |

---

## 🛠️ 调试与排障建议

| 排查场景 | 排查点 |
|---|---|
| 返回的时间是 UTC，但前端期望北京时间 | ① 检查请求是否带 `X-Timezone: Asia/Shanghai` ② 确认请求确实命中 `LocaleInterceptor` |
| 异常信息始终是英文 | ① 检查 `Accept-Language` ② 确认 `LocaleInterceptor` 已注册 ③ 确认 `i18n/messages_zh.properties` 存在且 key 命中 |
| 偶发性"串数据" | 几乎一定是 `LocaleZoneContext.clearAll()` 未调用，检查拦截器 / 异步任务 |
| Date 反序列化失败 | ① JSON 中时间字段是否带时区偏移 ② 后端是否仅支持 `ISO_OFFSET_DATE_TIME`，不接受 `yyyy-MM-dd HH:mm:ss` |

