# TFlow 多租户改造方案

[English](MULTI_TENANT_DESIGN.md)

| 项 | 值 |
|---|---|
| 分支 | `feature/multi-tenant` |
| 基线 commit | `43ddcea` |
| 文档日期 | 2026-11-11 |
| 目标 | ① 现有服务（auth/sys/bpm/mfa）可对外提供给租户使用 ② 租户的服务接入统一 OAuth2 认证授权 |

## 已确认的决策

| 决策点 | 结论 |
|---|---|
| 数据隔离模型 | 共享表 + `tenant_id` 列（MyBatis-Plus 租户拦截器） |
| 用户账号体系 | 租户内独立命名空间，`username` 租户内唯一 |
| 租户识别 | 由 OAuth2 `client_id` 反查 `sys_oauth_client.tenant_id` |
| 租户接入形态 | 租户注册 client + 自建资源服务器（验我们的 JWT） |

---

## 0. 摘要

**租户 = 一级隔离域（数据行级），client = 二级（应用级）**，两者叠加：

```
                    ┌─────────────────────────────────────┐
   tenant (租户)     │  tenant  ← 新增，一级隔离域            │
   一级隔离域        └───────────────┬─────────────────────┘
                                    │ tenant_id
        ┌───────────────────────────┼────────────────────────────┐
        │                           │                            │
   sys_oauth_client            user / dept / position / role    │
   (N 个，client_id 全局唯一)      + 4 张关联表                    │
        │                                                        │
        └──► permission (按 client 隔离，不做行级隔离) ◄────────┘
```

落地要改 **4 个面**：

1. **数据行** —— `tenant_id` 列 + MyBatis-Plus `TenantLineInnerInterceptor`
2. **令牌** —— JWT `tenant_id` claim
3. **上下文** —— `AuthUser.tenantId` + `X-Tenant-Context` 传播头
4. **登录入口** —— client → tenant 反查

**核心原则：租户身份必须在「签发 token」那一刻确定并写进 token，后面所有服务只认 token 里的租户，不认请求参数。**

---

## 1. 调研结论

### 1.1 现状全景

当前是 4 个微服务 + 共享认证：

| 服务 | 端口 | 库 | 职责 |
|---|---|---|---|
| `auth-server` | 19000 | `auth_server`（主）+ `sys_server`（外部） | OAuth2 授权服务器 + 登录 |
| `sys-server` | 19001 | `sys_server` | 用户/组织/权限/客户端注册表 |
| `mfa-server` | 19003 | `mfa_server` | MFA 因子 |
| `bpm-server` | 9002 | `bpm_server` | 流程引擎（Flowable） |

数据归属现状：

- `user` / `dept` / `position` / `role` / 4 张关联表 —— **全局，无任何隔离维度**
- `permission` —— 有 `client_id`（应用维度），**不是租户维度**
- `sys_oauth_client` —— OAuth2 客户端注册表，`client_id` 字符串全局唯一

### 1.2 关键事实

**事实 1：平台完全没有租户概念。**
全仓 `grep -ri "tenant\|TenantLine\|InterceptorIgnore\|tenant_id"` 只命中 `db/bpm-server/changelog/changelog-0.1.sql` 里 Flowable 自带的 `TENANT_ID_` 列，Java 代码零命中。属于全新建设。

**事实 2：已有一个「应用(client)」维度可复用。**
`permission.client_id → sys_oauth_client.id`。`sys_oauth_client` 就是 OAuth2 客户端注册表，由 `DaoRegisteredClientRepository`（DB 驱动）读取。它是**应用级**而非租户级，但正好是最自然的落点——一个租户注册 N 个 client。

**事实 3：登录是自建表单登录，不是 SAS 标准 consent 流程。**

```
POST /api/login (username, password)
  → UsernamePasswordAuthenticationFilter
  → DaoUserDetailsManager（UserDetailsService，只有一个 username 参数）
  → Feign UserFeignClient.getByUsername(username)
  → sys_server.user（username 全局唯一）
```

**事实 4：资源服务器不校验 `iss`。**
`NimbusJwtDecoder.withJwkSetUri(...)` 默认 validator 只校验时间戳。全仓 grep `JwtValidator|setJwtValidator|IssuerValidator` **零命中**——auth-server 明明签了 `iss`（`oauth2.server.uri`），却没有任何一方验证它。

**事实 5：权限判定完全走 DB，JWT 里的 authorities 是摆设。**
`ApiAuthorizationManager` 完全忽略 `authentication.getAuthorities()`，一律拿 `(userId, clientName)` 去 sys-server 查库。所以租户隔离必须落到 DB 查询路径上，只在 JWT 里加 claim 是不够的。

### 1.3 已存在的问题清单

以下问题**在多租户之前就存在**，但会被多租户放大，Phase 0 优先修：

| # | 问题 | 证据位置 | 后果 |
|---|---|---|---|
| 1 | refresh token **可跨 client 兑换** | `OAuth2RefreshTokenAuthenticationProvider.java:129` —— SAS 原本的 client 绑定校验被注释掉了 | A 租户的 refresh token 能被 B 租户 client 换走 |
| 2 | **无 issuer / audience 校验** | 全仓无 `JwtValidator`；`OAuth2ClientConfigurations.java:97-103` | A 租户的 token 能打 B 租户接口 |
| 3 | `client.status` 被忽略 | `DaoRegisteredClientRepository.java:37-41` | 停用的租户 client 照样能认证 |
| 4 | `permission.perm_code` DDL 全局唯一，代码却假设 `(client_id, perm_code)` | `db/sys-server/changelog/changelog-0.0.sql:50-51` vs `SysmPermission.java:28` | 现有矛盾，加租户前必须先修 |
| 5 | `DaoRegisteredClientRepository.save()` 空实现 | `DaoRegisteredClientRepository.java:27-30` | SAS 的 DCR 端点 `/connect/register` **开着但不能用**（会炸） |
| 6 | client secret 明文 `{noop}` 且在 API 响应里返回 | `SysOAuthClientServiceImpl.java:38`、`:118-120`；`SysOAuthClientController.java:89` | 租户接入前必须改 |
| 7 | 用户不存在时抛 NPE 而非 `UsernameNotFoundException` | `DaoUserDetailsManager.java:20-22` | 用户不存在会 500 而不是 401 |
| 8 | `status=0` 的用户仍可登录 | 同上 | 停用用户能登录 |
| 9 | 权限过滤是 fail-open（`clientId == null` 时不过滤） | `SysmPermissionServiceImpl.java:103,118,344,478,531,553` 六处 `if (clientId != null)` | 漏传 clientId = 返回全量权限。租户过滤**绝不能照抄这个写法** |
| 10 | 无逻辑删除、无 `BaseEntity` | 全仓无 `@TableLogic` | 删除是物理删除；`CommonMetaObjectHandler` 的自动填充只对标了 `@TableField(fill=...)` 的字段生效，目前只有 `SysOAuthClient` 有 |

---

## 2. 目标模型

### 2.1 隔离维度选择

| 维度 | 作用 | 实现 |
|---|---|---|
| `tenant_id`（行级） | 租户私有数据隔离：人、组织、角色 | MyBatis-Plus 租户拦截器自动加条件 |
| `client_id`（现有） | 应用/菜单归属，跨应用权限隔离 | 已有，服务层做「可见范围」约束 |

### 2.2 职责划分

| 对象 | 隔离方式 | 跨租户可见性 |
|---|---|---|
| `tenant` | 不隔离 | 全局 |
| `sys_oauth_client` | 加 `tenant_id` 列但**不**走拦截器 | 全局（client_id 全局唯一） |
| `user` / `dept` / `position` / `role` | `tenant_id` + 拦截器 | 仅本租户 |
| `user_position` / `position_role` / `role_perm` / `user_extra_role` | `tenant_id` + 拦截器 | 仅本租户 |
| `permission` | **不加 `tenant_id`**，不走拦截器 | 平台权限全局；租户权限按 `client_id` 归属 |

### 2.3 为什么 `permission` 不做行级隔离

这是整套方案里最容易设计错的一处。

平台的 API 权限树（`client_id = sys-server` 那约 150 行，seed 于 `changelog-0.0.sql:577-610`）是**所有租户共用的平台能力**。租户用户的角色必须引用这些 API 权限——否则租户用户调不了平台的任何接口。

如果 `permission` 带 `tenant_id` 且参与拦截器，那么：

```
SELECT ... FROM role_perm rp JOIN permission p ON rp.perm_id = p.id
```

拦截器会给 JOIN 里的**每张表**都加条件 → `rp.tenant_id = A AND p.tenant_id = A` → 平台 API 权限永远查不到 → **全平台鉴权直接崩**。

所以：**租户隔离落在「人」和「组织」上，不落在「平台能力」上。**

- 租户自己的菜单树 → 用 `permission.client_id` 区分（租户注册自己的 client，权限挂在自己 client 下）
- 平台的 API 权限树 → 全局共享
- 租户可见的权限范围 = **平台 client 的权限 ∪ 自己租户 client 的权限**，在服务层硬约束

> 备选方案：每租户复制一份平台权限树（`tenant_id` 进 permission）。好处是拦截器可以一刀切；坏处是每个租户 ~150 行、平台新增 API 权限时要给所有租户同步。可作为后续备选，本文按「permission 全局」推进。

---

## 3. 数据模型改造

### 3.1 新增 `tenant` 表

```sql
-- db/sys-server/changelog/changelog-0.1.sql
--liquibase formatted sql

--changeset abel:202611110900-1 labels:init-tenant context:init-tenant
--comment: 租户表
--rollback DROP TABLE IF EXISTS sys_server.tenant;

create table sys_server.tenant
(
    id          bigint auto_increment primary key,
    tenant_code varchar(50)  not null comment '租户编码，登录/路由用',
    tenant_name varchar(100) not null,
    status      tinyint default 1 null comment '1启用 0禁用',
    expire_at   datetime null comment '到期时间，null 永久',
    remark      varchar(500) null,
    create_time datetime default current_timestamp null,
    constraint tenant_code unique (tenant_code)
) comment '租户表';
```

`sys_oauth_client` 增加：

```sql
alter table sys_server.sys_oauth_client
    add column tenant_id bigint null comment '归属租户 id' after client_id;
```

### 3.2 `tenant_id` 分布

| 表 | 加列 | 走拦截器 | 说明 |
|---|---|---|---|
| `tenant` | — | 否 | 本身不隔离 |
| `sys_oauth_client` | ✅ | **否** | 全局注册表；auth-server 查它时无租户上下文 |
| `user` | ✅ | ✅ | |
| `dept` | ✅ | ✅ | |
| `position` | ✅ | ✅ | |
| `role` | ✅ | ✅ | |
| `user_position` | ✅ | ✅ | 关联表也必须带，否则 JOIN 加条件时报 Unknown column |
| `position_role` | ✅ | ✅ | 同上 |
| `role_perm` | ✅ | ✅ | 同上 |
| `user_extra_role` | ✅ | ✅ | 同上 |
| `permission` | ❌ | ❌ | 见 2.3 |

### 3.3 唯一键调整

| 表 | 现在 | 改成 | 理由 |
|---|---|---|---|
| `user` | `username` 全局唯一 | `(tenant_id, username)` | 租户内独立命名空间 |
| `dept` | `dept_code` 全局唯一 | `(tenant_id, dept_code)` | |
| `position` | `pos_code` 全局唯一 | `(tenant_id, pos_code)` | |
| `role` | `role_code` 全局唯一 | `(tenant_id, role_code)` | |
| `permission` | `perm_code` 全局唯一 | `(client_id, perm_code)` | 修问题 #4；permission 不做租户隔离，`client_id` 已保证跨应用唯一 |

`sys_oauth_client.client_id` 目前**没有**唯一约束（`changelog-0.0.sql:129-146`），但代码假设唯一（`SysOAuthClientServiceImpl.java:100-105` 查重后抛 `validation.client.duplicated`）。建议顺手补上唯一索引，否则并发建 client 会产生重复行。

### 3.4 MyBatis-Plus 租户拦截器

`function/tflow-mybatis-plus/src/main/java/com/tflow/function/mybatisplus/config/MyBatisConfig.java`（当前只有分页插件）：

```java
@Bean
@ConditionalOnProperty(name = "tflow.tenant.enabled", havingValue = "true")
public MybatisPlusInterceptor mybatisPlusInterceptor(TenantLineHandler tenantLineHandler) {
    MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
    // 租户插件必须在分页插件之前
    interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(tenantLineHandler));
    interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
    return interceptor;
}
```

新增 `function/tflow-mybatis-plus/.../config/TenantLineHandlerImpl.java`：

```java
@Component
public class TenantLineHandlerImpl implements TenantLineHandler {

    @Override
    public Expression getTenantId() {
        Long tenantId = UserUtils.currentTenantId();
        // fail-closed：拿不到租户时返回永不匹配的值，绝不能"不过滤"
        return new LongValue(tenantId == null ? -1L : tenantId);
    }

    @Override
    public String getTenantIdColumn() {
        return "tenant_id";
    }

    @Override
    public boolean ignoreTable(String tableName) {
        // permission 见设计文档 2.3：平台能力全局共享，不做行级隔离
        return "tenant".equals(tableName)
                || "sys_oauth_client".equals(tableName)
                || "permission".equals(tableName);
    }
}
```

**三个必须遵守的点：**

1. **fail-closed。** MP 官方示例写 `new LongValue(1)` 那种「兜底到租户 1」是 fail-open 到一个真实租户，绝不能抄。拿不到租户就返回 `-1`（查不到任何行），宁可 403 也不能返回全量。
2. **顺序。** 租户插件必须在 `PaginationInnerInterceptor` 之前，否则 count 语句与主查询的 WHERE 条件不一致。
3. **显式放行。** 内部接口、平台运维接口用 `@InterceptorIgnore(tenantLine = "true")`。

`mybatis-plus-jsqlparser` 已是 `tflow-mybatis-plus` 的依赖，无需新增。

### 3.5 模块装配注意事项

`tflow-web-core` → `tflow-mybatis-plus`，而 4 个 app 全部依赖 `tflow-web-server` → `tflow-web-core`，所以**四个 app 都会扫到共享的 `ShardingMyBatisConfig`**。

但 auth-server 另有一个自己的 `app/tflow-auth/tflow-auth-server/.../config/MybatisConfig.java`：

```java
@MapperScan(value = "com.tflow.app.auth.server.mapper", sqlSessionFactoryRef = "externalSqlSessionFactory")
```

它手搓了 `externalSqlSessionFactory`（绑 `sys_server` 库），只加了分页插件，**不会**应用共享 `ShardingMyBatisConfig` 里的拦截器 bean。

两个 `@MapperScan`（全局 `com.tflow` vs auth-server 专用）会重复注册 auth-server 的 mapper，靠 `BeanOverrideListener` 强开的 `allow-bean-definition-overriding=true` 兜住。

> **结论：auth-server 不应启用租户拦截器**（它只读全局的 `sys_oauth_client`，该表本身也在 `ignoreTable` 里）。用 `@ConditionalOnProperty` 开关 + auth-server 显式不配 `tflow.tenant.enabled=true` 即可。加拦截器时需实测确认 auth-server 的 mapper 最终绑的是哪个 factory。

### 3.6 数据迁移（Liquibase）

`db/README.md` 规范：改数据的 SQL 要写 `--rollback`，并按「建备份表 → 备份数据 → 变更 → 回滚 SQL」四段式模板写。

迁移顺序（新建 `db/sys-server/changelog/changelog-0.1.sql`）：

1. 建 `tenant` 表，插入 `platform` 租户（id = 1）
2. 各表加 `tenant_id` 列（**先 nullable**）
3. 回填：`UPDATE ... SET tenant_id = 1`（把现有 admin 用户、dept/role/position、150 条 permission、4 个内部 client 全部归到 platform 租户）
4. 改 `tenant_id` 为 `not null`
5. 改唯一键为复合
6. 修 `permission.perm_code` 唯一键

`db/<schema>/changelog-root.yaml` 是 `includeAll: path: changelog`，新文件自动纳入。

---

## 4. 认证链路改造

### 4.1 现状时序

```
租户应用 → GET /api/auth-server/oauth2/authorize?client_id=acme-web&...
   ↓ 未登录 → LoginUrlAuthenticationEntryPoint("/user/login")
SPA  → POST /api/login   (username, password)      ← 此刻只有 username，没有租户
   ↓ DaoUserDetailsManager → Feign → sys_server.user (username 全局唯一)
   ↓ 密码校验 → session 建立 → 302 回 authorize → code → 租户应用
```

`DaoUserDetailsManager` 实现的是 Spring 的 `UserDetailsService`（只有一个 `username` 参数），装不下租户；`UserFeignClient.getByUsername` 也只有一个路径变量。**登录这一步必须改签名。**

### 4.2 租户从哪来：authorize 端点解析

在 `/api/auth-server/oauth2/authorize` 时，`client_id` 一定在 query 参数里（OAuth2 规范强制）。此时把 `client_id` → `tenant_id` 解析出来写进 HTTP session。

**为什么不在登录时从 SAS 的 session 里反解 `OAuth2AuthorizationRequest`**：那是 SAS 的内部存储格式（`HttpSessionOAuth2AuthorizationRequestRepository` 的 attribute 名与 value 结构），跨版本会碎。自己写 session key，版本无关、可调试、可打日志。

### 4.3 `TenantResolutionFilter`（新增）

位置：`app/tflow-auth/tflow-auth-server/src/main/java/com/tflow/app/auth/server/security/filter/TenantResolutionFilter.java`

```java
public class TenantResolutionFilter extends OncePerRequestFilter {

    public static final String TENANT_SESSION_KEY = "TFLOW_TENANT_ID";

    @Autowired
    private SysOAuthClientService sysOAuthClientService;

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse resp, FilterChain chain)
            throws ServletException, IOException {
        String clientId = req.getParameter("client_id");
        if (StringUtils.hasText(clientId)) {
            SysOAuthClient client = sysOAuthClientService.getByClientId(clientId);
            if (client != null && client.getTenantId() != null) {
                req.getSession(true).setAttribute(TENANT_SESSION_KEY, client.getTenantId());
            }
        }
        chain.doFilter(req, resp);
    }
}
```

注册在 auth-server 的 `authorizationServerSecurityFilterChain` 里，匹配 `authorizationServer.getEndpointsMatcher()`，并置于 `UsernamePasswordAuthenticationFilter` 之前。

配套：`SysOAuthClient` 实体（auth-server 与 sys-server 两份）加 `tenantId` 字段；`SysOAuthClientService.getByClientId` 返回含 `tenantId` 的对象。

### 4.4 `TenantAwareAuthenticationProvider`（新增）

因为 `UserDetailsService` 接口只有一个参数，装不下租户，所以**自定义 `AuthenticationProvider` 替换** Spring Boot 自动装配的 `DaoAuthenticationProvider`（`InitializeUserDetailsBeanManagerConfigurer` 只在没有自定义 provider 时才生效）。

位置：`app/tflow-auth/tflow-auth-server/.../security/provider/TenantAwareAuthenticationProvider.java`

```java
@Component
public class TenantAwareAuthenticationProvider implements AuthenticationProvider {

    private final UserFeignClient userFeignClient;
    private final PasswordEncoder passwordEncoder;

    @Override
    public Authentication authenticate(Authentication authentication) throws AuthenticationException {
        String username = authentication.getName();
        String rawPassword = String.valueOf(authentication.getCredentials());

        Long tenantId = TenantSessionHolder.getTenantId();   // 从 session 读
        if (tenantId == null) {
            throw new BadCredentialsException("validation.tenant.required");
        }

        UserInfo user = userFeignClient.getByUsername(tenantId, username);   // 新接口
        if (user == null) {
            // 不区分「无此用户」和「密码错误」，避免泄露租户内账号是否存在
            throw new BadCredentialsException("validation.user.notfound");
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            throw new BadCredentialsException("validation.user.disabled");
        }
        if (!passwordEncoder.matches(rawPassword, user.getPassword())) {
            throw new BadCredentialsException("validation.user.badpassword");
        }

        AuthUser authUser = new AuthUser(user.getId(), tenantId, username, user.getPassword(), List.of());
        return new UsernamePasswordAuthenticationToken(authUser, null, List.of());
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
    }
}
```

注册后 `DaoUserDetailsManager` 可整体退役（或保留给其它 `UserDetailsService` 调用方）。

> 密码校验用 `passwordEncoder.matches(...)`，对应 `CommonSecurityConfig.java:23-26` 的 `DelegatingPasswordEncoder`。现有 seed 用户的密码是 `{bcrypt}$2a$10$...` 格式（`changelog-0.0.sql:221-223`），可直接用。

### 4.5 sys-server 侧新接口

```
GET /internal/user/tenant/{tenantId}/username/{username}
```

- 实现于 `app/tflow-sys/tflow-sys-server/.../controller/internal/SysUserInternalController.java`
- 契约加在 `app/tflow-sys/tflow-sys-client/.../feign/UserFeignClient.java`

**这个接口走的是平台自己的 client_credentials token**（`client_only=true`），租户来自路径参数而非 token，所以：

1. 必须 `@InterceptorIgnore(tenantLine = "true")` 放行拦截器，然后**在 SQL 里显式带 `tenant_id = ?`**——显式条件比隐式拦截器更可靠
2. 必须校验 tenant 存在且 `status=1`，否则 404
3. 错误提示不得泄露「该租户下无此用户」

### 4.6 兜底路径

session 里没有 tenant 的场景（用户直接打开登录页，没走 authorize）：

1. 登录表单加一个可选 `tenant` 字段（租户编码）→ `TenantAwareAuthenticationProvider` 优先用 session，其次用表单参数
2. 两者都没有 → 报 `validation.tenant.required`
3. **平台自己的 4 个内部 client（`auth-server`/`sys-server`/`bpm-server`/`mfa-server`）归属 `platform` 租户** → 走 authorize 流程时自动解析到它，seed 数据要回填

### 4.7 顺带修复

- `DaoUserDetailsManager.loadUserByUsername` 用户不存在时的 NPE → `UsernameNotFoundException`
- `status=0` 的用户仍可登录 → 补校验
- `AjaxAuthenticationFailureHandler` 目前统一返回 `validation.user.notfound`（`AjaxAuthenticationFailureHandler.java:29`），保持模糊提示，不要按租户区分文案

---

## 5. 令牌与上下文

### 5.1 `AuthUser` 增加 `tenantId`

`function/tflow-common/src/main/java/com/tflow/function/common/security/entity/AuthUser.java`：

```java
@Data
public class AuthUser extends User {

    private Long userId;
    private Long tenantId;      // 新增

    public AuthUser(Long userId, Long tenantId, @Nullable String username,
                    @Nullable String password, Collection<? extends GrantedAuthority> authorities) {
        super(username, password, authorities);
        this.userId = userId;
        this.tenantId = tenantId;
    }
}
```

> 构造器签名变更 → 所有调用点都要改：`DaoUserDetailsManager`、`JwtAuthenticationAuthUserConverter`、`InternalAuthenticationFilter`、`LoginAuthenticationSuccessHandler`、mfa/bpm 相关代码。**这是本次改造中编译错误最集中的地方。**

`InternalAuthentication`（`function/tflow-common/.../security/authentication/InternalAuthentication.java:11-41`）已经带了 `clientId`，同样补 `tenantId`。

### 5.2 `UserUtils` 增加 `currentTenantId()`

`function/tflow-common/src/main/java/com/tflow/function/common/security/UserUtils.java`：

```java
public static Long currentTenantId() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth instanceof AuthUserAuthentication a && a.getAuthUser() != null) {
        return a.getAuthUser().getTenantId();
    }
    return null;
}
```

顺带把现有 `currentUserId()` 的裸 cast 改成 null-safe——现在 `InternalAuthentication` 的 `authUser` 可能是 null（`ServiceAuthenticationConverter` 构造时传 null），会 NPE。

### 5.3 JWT claim

`app/tflow-auth/tflow-auth-server/src/main/java/com/tflow/app/auth/server/config/JwtConfiguration.java:121-136` 是**唯一的 claim 注入口**：

```java
@Bean
public OAuth2TokenCustomizer<JwtEncodingContext> tokenCustomizer() {
    return context -> {
        Authentication principal = context.getPrincipal();
        JwtClaimsSet.Builder claims = context.getClaims();

        if (principal.getPrincipal() instanceof AuthUser authUser) {
            claims.claim("user_id", authUser.getUserId());
            claims.claim("tenant_id", authUser.getTenantId());          // 新增
        } else if (principal instanceof OAuth2ClientAuthenticationToken clientAuth) {
            claims.claim("client_only", true);
            claims.claim("cid", clientAuth.getName());
            claims.claim("tenant_id", clientTenantId);                   // client 归属的租户
        }
    };
}
```

client token 的 `tenant_id` 从 `RegisteredClient` 取。`RegisteredClient` 没有任意元数据字段，但 `ClientSettings` 支持自定义 setting：

```java
// DaoRegisteredClientRepository
clientBuilder.setSetting("tenant_id", client.getTenantId());
```

### 5.4 资源服务器侧

`function/tflow-security-resource-server/.../converter/JwtAuthenticationAuthUserConverter.java:22-36`：

```java
Long userId = jwt.getClaim("user_id");
Long tenantId = jwt.getClaim("tenant_id");
AuthUser authUser = new AuthUser(userId, tenantId, "empty", null, List.of());
```

### 5.5 服务间传播：`X-Tenant-Context`

和现有 `X-User-Context` 完全对称，加第三个通道：

| 通道 | 生产者 | 消费者 |
|---|---|---|
| `X-User-Context` | `FeignConfig.requestInterceptor`（`function/tflow-open-feign/.../config/FeignConfig.java:103-112`，第 109 行写头） | `InternalAuthenticationFilter.java:71-84` |
| **`X-Tenant-Context`** | 同上 | 同上 |

```java
// FeignConfig.requestInterceptor
Long userId = UserUtils.currentUserId();
if (userId != null) {
    template.header(FEIGN_USER_CONTEXT_HEADER, userId + "");
}
Long tenantId = UserUtils.currentTenantId();
if (tenantId != null) {
    template.header(FEIGN_TENANT_CONTEXT_HEADER, tenantId + "");
}
```

> **常量有两份拷贝**：`TokenConstants.java:25`（`tflow-common`）和 `Constants.java:4`（`tflow-open-feign`）各写了一遍 `"X-User-Context"` 字面量，`TokenConstants` 自己的注释就写了「值必须与 … 保持同步」。加租户头时**顺手把两份合并到 `tflow-common` 一处**，别再抄第三份。

> `RestTemplate` 目前**没有任何拦截器**（`RestTemplateConfig.java:10-13` 是裸的 `new RestTemplate()`），走 RestTemplate 的调用不会带租户。若后续有这类调用需补。

> mfa-server 与 bpm-server 大量依赖 `X-User-Context` 反查当前用户（`SysMfaFactorServiceImpl.java:416,431`、`RuntimeServiceImpl.java:203,303,435,493`），它们同样需要租户上下文。

### 5.6 令牌 claim 全表

| claim | 值 | 来源 | 现状 |
|---|---|---|---|
| `iss` | `oauth2.server.uri` | SAS `JwtGenerator` | 已有，**但无人校验** |
| `sub` | 用户 token = username；client token = client_id | SAS | 已有 |
| `aud` | `[client_id]`（单元素数组） | SAS | 已有，**未校验**（可用于堵洞） |
| `iat`/`nbf`/`exp` | 按 client 的 `access_token_validity` | SAS | 已有 |
| `jti` | 随机 UUID | SAS | 已有 |
| `scope` | 授权 scope | SAS | 已有 |
| `user_id` | `AuthUser.getUserId()` | 自定义 | 已有 |
| `client_only` | `true` | 自定义 | 已有 |
| `cid` | client_id | 自定义 | 已有 |
| **`tenant_id`** | 租户 id | 自定义 | **新增** |

> `aud` 由 SAS 自动设为 `[registeredClient.getClientId()]`——这正好可以拿来做 audience 校验，**不需要额外签发逻辑**。

---

## 6. 租户接入统一认证

### 6.1 租户注册 client

在 `SysOAuthClientController` / `ClientCreateRequest` 上增加 `tenantCode`（只允许平台超管建，或租户管理员只能在自己租户下建）。

`client_id` 全局唯一 → **建议租户的 client_id 带租户前缀**（`acme-web`、`acme-backend`），避免撞名。

同时修问题 #3——`DaoRegisteredClientRepository.findByClientId` 里加：

```java
if (client.getStatus() == null || client.getStatus() != 1) {
    return null;   // 停用的 client 直接不可用
}
```

### 6.2 租户的资源服务器：推荐零改造的方式

auth-server 已经暴露标准 OIDC discovery（`/.well-known/openid-configuration`，SAS 默认开启）。**租户直接用 Spring Boot 官方 starter 即可，一行配置：**

```yaml
spring:
  security:
    oauth2:
      resourceserver:
        jwt:
          issuer-uri: https://dev.auth.myservice.xin
```

这会自动做 `iss` 校验 + 通过 discovery 拉 JWKS。租户拿到 `tenant_id` claim 后可据此路由自己的数据。

我们这边要保证 discovery 里的 issuer 与实际端点一致——端点都在 `/api/auth-server/oauth2/**` 前缀下（`AuthorizationServerSettings` 硬编码于 `OAuth2AuthorizationServerConfiguration.java:44-54`），discovery 文档会如实列出，OK。

### 6.3 平台自身资源服务器：补 issuer / audience 校验

`function/tflow-security-resource-server/.../config/OAuth2ClientConfigurations.java:97-103`：

```java
@Bean
@ConditionalOnMissingBean(JwtDecoder.class)
public JwtDecoder jwtDecoder(RestTemplate restTemplate) {
    NimbusJwtDecoder decoder = NimbusJwtDecoder
            .withJwkSetUri(jwkSetUri)          // 补 scheme，不再写死 http
            .restOperations(restTemplate)
            .build();
    decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
            new JwtIssuerValidator(issuerUri),  // 补 iss 校验
            new JwtAudienceValidator(allowedAudiences),
            new TenantClaimValidator()));       // tenant_id 必须存在
    return decoder;
}
```

注意当前 `jwkSetUri` 在 **5 处**写死了 `http://`：

- `OAuth2ClientConfigurations.java:55, 69, 100, 111`
- `ResourceServerSecurityConfig.java:162`

需要补一个 scheme（`oauth2.server.scheme` 或直接复用 `oauth2.server.uri` 的 scheme）。

**audience 白名单规则：**

- 平台内部服务之间是 client_credentials（`aud` = 调用方服务名），所以平台资源服务器配 `oauth2.server.audiences: [auth-server, sys-server, bpm-server, mfa-server]`
- 租户的资源服务器配自己的 client_id → **A 租户的 token（`aud=acme-web`）打不进 B 租户接口**

### 6.4 恢复 refresh token 的 client 绑定校验

`OAuth2RefreshTokenAuthenticationProvider.java:129` 那段被注释的校验要拿回来：

```java
if (!registeredClient.getId().equals(authorization.getRegisteredClientId())) {
    throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_GRANT);
}
```

当时的注释理由是「我们需要在多个应用里面都能自动刷新 Token」。**这个需求应该用「平台内部 client 之间共享 refresh token」来实现，而不是「放开所有 client」。**

折中做法：给 `SysOAuthClient` 增加「允许哪些 client 用我的 refresh token」的字段（或复用 `additional_information` 存 JSON），平台内部 4 个 client 互相放行，租户 client 之间严格隔离。

> `additional_information varchar(4096)` 目前完全没被 `DaoRegisteredClientRepository` 读取，是零改造成本放租户元数据的地方。

### 6.5 平台调租户的服务（反向，二期）

我们的平台要调租户自己的服务，需要每个租户登记「我们的平台 client」，或用 `client_credentials` + 租户在 sys-server 登记我们的 client。属于二期范围。

---

## 7. 权限模型改造

`ApiAuthorizationManager`（`function/tflow-security-resource-server/.../authorize/ApiAuthorizationManager.java:36-66`）完全忽略 JWT 里的 authorities，一律拿 `(userId, clientName)` 查库。租户隔离必须落到 DB 查询路径：

```
PermissionFeignClient.checkPermission(userId, clientName, req)
  → checkPermission(userId, tenantId, clientName, req)
```

**`tenantId` 从资源服务器侧的 `AuthUser.tenantId` 取**（来自 JWT claim），不要在 sys-server 里按 userId 反查——每次鉴权多一次 IO。

sys-server 侧改动：

| 位置 | 改动 |
|---|---|
| `SysmPermissionServiceImpl.getUserRoleIds(userId)` | 加 tenant 条件 |
| `SysmPermissionServiceImpl.getPermIdsByRoleIds(roleIds)` | 加 tenant 条件 |
| `SysmPermissionServiceImpl.getCurrentUserMenuTree(clientId)` | **校验 clientId 的租户归属**：必须属于「当前租户」或「platform」，否则 403 |
| `role_perm` 绑定 | 只能关联 platform 的权限或自己租户的权限 |
| 权限列表接口 | 只返回「platform client ∪ 自己租户 client」的权限 |

> **`getCurrentUserMenuTree` 的 clientId 来自前端请求参数**——必须校验，否则 A 租户可以传 B 租户的 clientId 拿到别人的菜单树。

---

## 8. 实施计划

### Phase 0 — 打地基（不改行为，风险最低，先做）

| 改动 | 文件 |
|---|---|
| 修 `perm_code` 唯一键 → `(client_id, perm_code)` | `db/sys-server/changelog/changelog-0.1.sql` |
| 补 `sys_oauth_client.client_id` 唯一索引 | 同上 |
| `client.status` 生效 | `DaoRegisteredClientRepository.java:37-41` |
| 实现 `DaoRegisteredClientRepository.save()` | 同上 `:27-30` |
| 补 `iss` + `aud` 校验，jwkSetUri 补 scheme | `OAuth2ClientConfigurations.java:97-103`、`:55,69,100,111`；`ResourceServerSecurityConfig.java:162` |
| 恢复 refresh token 的 client 绑定（带内部白名单） | `OAuth2RefreshTokenAuthenticationProvider.java:129` |
| client secret 改 `{bcrypt}`，创建时一次性返回 | `SysOAuthClientServiceImpl.java:38`、`:118-120`；`SysOAuthClientController.java:89` |
| 修 NPE / 补 `status` 校验 | `DaoUserDetailsManager.java:20-22` |

**验证**：现有登录、授权码换 token、刷新 token、内部服务互调全部回归通过。

### Phase 1 — 租户模型落地（DDL + 实体 + 拦截器，默认关）

| 改动 | 文件 |
|---|---|
| 建 `tenant` 表 + 各表加 `tenant_id` + 复合唯一键 + 数据回填 | `db/sys-server/changelog/changelog-0.1.sql` |
| 实体加 `tenantId` | 8 个 `Sysm*` 实体（sys-server）+ 2 个 `SysOAuthClient`（auth-server、sys-server） |
| `TenantLineHandlerImpl` + 拦截器（带开关） | `function/tflow-mybatis-plus/.../config/` |
| 租户管理 CRUD（平台超管） | `app/tflow-sys/tflow-sys-server/.../controller/SysTenantController.java`（新增） |

**验证**：`tflow.tenant.enabled` 关闭时行为与改造前完全一致；打开后现有数据（都在 platform 租户）仍可正常查询。

### Phase 2 — 认证链路带租户（核心）

| 改动 | 文件 |
|---|---|
| `TenantResolutionFilter`（新增） | `app/tflow-auth/tflow-auth-server/.../security/filter/` |
| `TenantAwareAuthenticationProvider`（新增） | `app/tflow-auth/tflow-auth-server/.../security/provider/` |
| sys-server 新内部接口 + Feign 契约 | `SysUserInternalController`、`ExternalUserFeignClient` |
| `AuthUser.tenantId` + `UserUtils.currentTenantId()` | `function/tflow-common/.../security/` |
| JWT `tenant_id` claim | `JwtConfiguration.java:121-136`；`DaoRegisteredClientRepository` |
| 资源服务器读 `tenant_id` | `JwtAuthenticationAuthUserConverter.java:22-36` |
| `X-Tenant-Context` 传播 | `FeignConfig.java:103-112`；`InternalAuthenticationFilter.java:71-84`；`TokenConstants` |
| 权限查询带 tenant | `SysmPermissionServiceImpl`；`PermissionFeignClient` |
| **打开 `tflow.tenant.enabled=true`** | 各 app 的 `application-local.yml` / Nacos 配置 |

**验证**：建两个租户、各建一个用户，交叉登录后互相查不到对方数据。

### Phase 3 — 租户接入

- client 管理 API 带 `tenantCode`
- `sys_oauth_client.tenant_id` 回填（4 个内部 client → platform）
- 写对外《租户接入文档》：issuer-uri 接法、PKCE 要求、`tenant_id` claim 语义、aud 规则、client 凭证发放流程

### Phase 4 — 其余服务

- **mfa**：`sys_mfa_factor` / `sys_mfa_factor_template` / `sys_mfa_audit_log` 加 `tenant_id`（MFA 因子绑定用户，必须跟租户）
- **bpm**：Flowable 原生有 `TENANT_ID_` 列，可用 `tenantId` 传入；`sys_flow_definition` / `sys_flow_version` / `sys_form` / `sys_flow_instance` / `sys_flow_task` 加 `tenant_id`
- 审计日志带 `tenant_id`

---

## 9. 风险与坑

1. **租户插件与分页插件的顺序** —— 租户在前，分页在后。反了 count 语句和主查询条件不一致。
2. **必须 fail-closed** —— 拿不到租户时返回永不匹配的值，别抄 MP 官方示例的「兜底租户 1」。
3. **`@InterceptorIgnore` 用错地方** —— 内部接口忘了放行会 404/空结果；反过来该放行的忘了放行会造成越权。建议加一条检查规则：**所有 `/internal/**` 接口必须有这个注解**。
4. **关联表也必须有 `tenant_id` 列** —— MP 的租户拦截器会给 JOIN 里的每张表都加条件，关联表缺列直接报 Unknown column。
5. **线程池 / `@Async` 丢上下文** —— `SecurityContextHolder` 默认 `MODE_THREADLOCAL`，异步任务里租户为空 → 查不到数据。用 `DelegatingSecurityContextExecutor`，或把 tenantId 作为参数显式传。
6. **缓存 key 要带租户** —— `SysOAuthClientServiceImpl.clientIdCache`（`:31`）、Ehcache 里的任何业务缓存。
7. **Excel 导入导出** —— `SysmUserServiceImpl.exportUsers()` 导全量，拦截器会自动过滤（好事）；但 `importUsers` 要校验目标租户，不能把 A 租户的文件导进 B 租户。
8. **登录错误提示** —— `username` 改成租户内唯一后，错误提示不要区分「该租户下无此用户」和「密码错误」，统一模糊提示。
9. **`client_secret` 现状是明文 `{noop}` 且会在 API 响应里返回** —— 租户接入前必须改成 `{bcrypt}` + 只在创建时返回一次。
10. **三个「id」语义别混**：
    - `permission.client_id` = 前端应用/菜单归属
    - `sys_oauth_client.tenant_id` = 租户归属
    - `user.tenant_id` = 数据归属
11. **`AuthUser` 构造器签名变更**是编译错误最集中的地方——`DaoUserDetailsManager`、`JwtAuthenticationAuthUserConverter`、`InternalAuthenticationFilter`、`LoginAuthenticationSuccessHandler`、mfa/bpm 相关代码全要改。
12. **`tflow-web-core` 不是自动配置** —— 没有 `AutoConfiguration.imports`，全靠各 app 的 `@ComponentScan("com.tflow")`。新增的 `@Component` 会被扫到；但新增的 `@Configuration` 若放在 `tflow-web-core` 里，四个 app 全部生效，要确认这是想要的。
13. **Feign client 的 client_id 硬编码为 `spring.application.name`** —— `OAuth2ClientConfigurations.java:42-74` 里 `ClientRegistration` 的 clientId 就是 app 名。租户注册自己的 client 后，租户的服务用 `tflow-security-resource-server` 时会被强制用 app 名当 client_id，需要改造这个模块或让租户用官方 starter（见 6.2）。

---

## 10. 待确认事项

1. **`permission` 不做行级隔离**这个判断是否认可？认可则「租户可见权限 = platform client ∪ 自己租户 client」需在服务层硬约束（Phase 2 工作量）。
2. **平台超管是否需要跨租户查看数据？** 若需要，得加「以某租户身份操作」的能力，复杂度不低。建议 Phase 1 先只做单租户视图，跨租户查询走独立运维接口。
3. **租户的 client 是否允许自助注册**（走 SAS 的 DCR `/connect/register`）？建议先做平台审批（Phase 3），自助注册放二期。若要做，必须先实现 `DaoRegisteredClientRepository.save()`（问题 #5）。

---

## 附录 A：现状代码索引

| 关注点 | 文件 |
|---|---|
| 授权服务器过滤器链 | `app/tflow-auth/tflow-auth-server/.../config/OAuth2AuthorizationServerWebSecurityConfiguration.java`（auth 链 `:72-121`，MFA 链 `:130-144`，登录链 `:153-177`） |
| 端点路径 / issuer / client repo | `app/tflow-auth/tflow-auth-server/.../config/OAuth2AuthorizationServerConfiguration.java`（issuer `:21-31`，端点 `:44-54`，repo bean `:62-65`） |
| JWT 签名密钥 + claim 定制 | `app/tflow-auth/tflow-auth-server/.../config/JwtConfiguration.java`（jwkSource `:69-85`，tokenGenerator `:87-97`，jwtDecoder `:100-103`，tokenCustomizer `:121-136`）、`config/JwkProperties.java` |
| PasswordEncoder / UserDetailsService | `app/tflow-auth/tflow-auth-server/.../config/CommonSecurityConfig.java`（`:16-21` / `:23-26` / `:28-31`） |
| 双数据源 | `app/tflow-auth/tflow-auth-server/.../config/DatasourceConfig.java`（primary `:14-19`，external `:21-25`） |
| auth-server 专用 SqlSessionFactory | `app/tflow-auth/tflow-auth-server/.../config/MybatisConfig.java`（`:17`、`:21-31`） |
| 客户端查询 | `app/tflow-auth/tflow-auth-server/.../security/repository/DaoRegisteredClientRepository.java`（save 空实现 `:27-30`，findByClientId `:37-78`） |
| 用户查询 | `app/tflow-auth/tflow-auth-server/.../security/repository/DaoUserDetailsManager.java`（`:14-23`） |
| 登录处理器 | `app/tflow-auth/tflow-auth-server/.../security/handler/{LoginAuthenticationSuccessHandler,OAuth2AuthenticationSuccessHandler,AjaxAuthenticationFailureHandler}.java` |
| MFA 门禁 | `app/tflow-auth/tflow-auth-server/.../security/mfa/MfaAuthorizationManager.java:47-89` |
| refresh token 补丁 | `app/tflow-auth/tflow-auth-server/.../security/provider/OAuth2RefreshTokenAuthenticationProvider.java:129` |
| 资源服务器主链 | `function/tflow-security-resource-server/.../config/ResourceServerSecurityConfig.java`（appName `:67-68`，oauth2ResourceServer `:160-169`，filters `:179-191`，internal 链 `:196-222`） |
| JwtDecoder / ClientRegistration | `function/tflow-security-resource-server/.../config/OAuth2ClientConfigurations.java`（registrations `:42-74`，jwtDecoder `:97-103`） |
| claim → Authentication | `function/tflow-security-resource-server/.../converter/JwtAuthenticationAuthUserConverter.java:22-36`、`converter/ServiceAuthenticationConverter.java:37-70` |
| 内部服务鉴权 filter | `function/tflow-security-resource-server/.../filter/InternalAuthenticationFilter.java:69-84` |
| 权限判定 | `function/tflow-security-resource-server/.../authorize/ApiAuthorizationManager.java:36-66` |
| 公共认证类型 | `function/tflow-common/.../security/entity/AuthUser.java`、`.../authentication/*`、`.../constant/TokenConstants.java:25`、`.../security/UserUtils.java` |
| Feign 上下文传播 | `function/tflow-open-feign/.../config/FeignConfig.java:103-112`、`.../config/Constants.java:4` |
| MyBatis-Plus 配置 | `function/tflow-mybatis-plus/.../config/MyBatisConfig.java:14-33`、`.../handler/CommonMetaObjectHandler.java:12-22` |
| sys-server 权限服务 | `app/tflow-sys/tflow-sys-server/.../service/impl/SysmPermissionServiceImpl.java`（clientId 过滤 `:103,118,344,478,531,553`） |
| sys-server 客户端服务 | `app/tflow-sys/tflow-sys-server/.../service/impl/SysOAuthClientServiceImpl.java`（缓存 `:31`，secret `:38`，查重 `:100-105`，更新 `:118-120`） |
| DDL | `db/sys-server/changelog/changelog-0.0.sql`（dept `:17`，permission `:36`，position `:60`，role `:84`，position_role `:95`，role_perm `:112`，sys_oauth_client `:129`，user `:148`，user_extra_role `:174`，user_position `:192`；admin seed `:221-223`，client seed `:239-266`，client:api 权限 `:577-610`）<br>`db/auth-server/changelog/changelog-0.1.sql:16-52`（`oauth2_authorization`） |

## 附录 B：本文档结论的核查方式

文中所有「现状」结论均经命令核实，非推测：

- 租户相关代码零命中：`grep -rn "TenantLineInnerInterceptor\|TenantLineHandler\|InterceptorIgnore" --include="*.java"` → 无输出
- 无 issuer 校验：`grep -rn "JwtValidator\|setJwtValidator\|IssuerValidator" --include="*.java"` → 无输出
- 无逻辑删除 / BaseEntity：`grep -rn "@TableLogic\|class BaseEntity" --include="*.java"` → 无输出
- jwkSetUri 写死 http：5 处命中（`OAuth2ClientConfigurations.java:55,69,100,111`、`ResourceServerSecurityConfig.java:162`）
- refresh token client 绑定校验被注释：`OAuth2RefreshTokenAuthenticationProvider.java:129`
- 权限过滤 fail-open：6 处 `wrapper.eq(SysmPermission::getClientId, clientId)`（`SysmPermissionServiceImpl.java:103,118,344,478,531,553`）
- `X-User-Context` 两份常量：`TokenConstants.java:25` 与 `Constants.java:4`
- 依赖链：`tflow-web-core` → `tflow-mybatis-plus`；4 个 app → `tflow-web-server` → `tflow-web-core`
