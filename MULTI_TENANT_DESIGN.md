# TFlow Multi-Tenant Transformation Plan

[中文](MULTI_TENANT_DESIGN.zh.md)

| Item | Value |
|---|---|
| Branch | `feature/multi-tenant` |
| Baseline commit | `43ddcea` |
| Document date | 2026-11-11 |
| Goals | ① Existing services (auth/sys/bpm/mfa) can be offered to tenants ② Tenant services integrate with unified OAuth2 authentication and authorization |

## Confirmed Decisions

| Decision point | Conclusion |
|---|---|
| Data isolation model | Shared tables + `tenant_id` column (MyBatis-Plus tenant interceptor) |
| User account system | Independent namespace within each tenant, `username` unique within a tenant |
| Tenant identification | Reverse-lookup `sys_oauth_client.tenant_id` from the OAuth2 `client_id` |
| Tenant integration form | Tenants register a client + build their own resource server (validating our JWT) |

---

## 0. Abstract

**Tenant = first-level isolation domain (row-level data), client = second-level (application-level)**, layered together:

```
                    ┌─────────────────────────────────────┐
   tenant           │  tenant  ← new, level-1 isolation   │
   level-1 domain   └───────────────┬─────────────────────┘
                                    │ tenant_id
        ┌───────────────────────────┼────────────────────────────┐
        │                           │                            │
   sys_oauth_client            user / dept / position / role    │
   (N clients, client_id globally unique)  + 4 join tables       │
        │                                                        │
        └──► permission (per-client isolation, no row-level isolation) ◄┘
```

Four areas need to change:

1. **Data rows** — `tenant_id` column + MyBatis-Plus `TenantLineInnerInterceptor`
2. **Token** — JWT `tenant_id` claim
3. **Context** — `AuthUser.tenantId` + `X-Tenant-Context` propagation header
4. **Login entry point** — client → tenant reverse lookup

**Core principle: tenant identity must be determined and written into the token at the moment the token is issued; all downstream services trust only the tenant in the token, not request parameters.**

---

## 1. Research Findings

### 1.1 Current State Overview

Currently there are 4 microservices + shared authentication:

| Service | Port | Database | Responsibility |
|---|---|---|---|
| `auth-server` | 19000 | `auth_server` (primary) + `sys_server` (external) | OAuth2 authorization server + login |
| `sys-server` | 19001 | `sys_server` | Users / organizations / permissions / client registry |
| `mfa-server` | 19003 | `mfa_server` | MFA factors |
| `bpm-server` | 9002 | `bpm_server` | Workflow engine (Flowable) |

Current data ownership:

- `user` / `dept` / `position` / `role` / 4 join tables — **global, with no isolation dimension whatsoever**
- `permission` — has `client_id` (application dimension), **not a tenant dimension**
- `sys_oauth_client` — OAuth2 client registry, `client_id` string globally unique

### 1.2 Key Facts

**Fact 1: The platform has no tenant concept at all.**
A repo-wide `grep -ri "tenant\|TenantLine\|InterceptorIgnore\|tenant_id"` only hits the Flowable built-in `TENANT_ID_` column in `db/bpm-server/changelog/changelog-0.1.sql`; zero hits in Java code. This is a greenfield build.

**Fact 2: There is already an "application (client)" dimension that can be reused.**
`permission.client_id → sys_oauth_client.id`. `sys_oauth_client` is the OAuth2 client registry, read by `DaoRegisteredClientRepository` (DB-driven). It is **application-level** rather than tenant-level, but it is exactly the most natural landing point — one tenant registers N clients.

**Fact 3: Login is a custom form login, not the SAS standard consent flow.**

```
POST /api/login (username, password)
  → UsernamePasswordAuthenticationFilter
  → DaoUserDetailsManager (UserDetailsService, only one username parameter)
  → Feign UserFeignClient.getByUsername(username)
  → sys_server.user (username globally unique)
```

**Fact 4: Resource servers do not validate `iss`.**
`NimbusJwtDecoder.withJwkSetUri(...)` with the default validator only checks timestamps. A repo-wide grep for `JwtValidator|setJwtValidator|IssuerValidator` has **zero hits** — auth-server clearly signs `iss` (`oauth2.server.uri`), yet nobody validates it.

**Fact 5: Authorization decisions are entirely DB-driven; the authorities in the JWT are decorative.**
`ApiAuthorizationManager` completely ignores `authentication.getAuthorities()` and always queries sys-server with `(userId, clientName)`. Therefore tenant isolation must be implemented on the DB query path; merely adding a claim to the JWT is not enough.

### 1.3 List of Existing Issues

The following issues **already existed before multi-tenancy**, but will be amplified by it; Phase 0 fixes them first:

| # | Issue | Evidence location | Consequence |
|---|---|---|---|
| 1 | refresh token **can be redeemed across clients** | `OAuth2RefreshTokenAuthenticationProvider.java:129` — SAS's original client binding check was commented out | Tenant A's refresh token can be redeemed by Tenant B's client |
| 2 | **No issuer / audience validation** | No `JwtValidator` anywhere; `OAuth2ClientConfigurations.java:97-103` | Tenant A's token can hit Tenant B's endpoints |
| 3 | `client.status` ignored | `DaoRegisteredClientRepository.java:37-41` | Disabled tenant clients can still authenticate |
| 4 | `permission.perm_code` DDL globally unique, but the code assumes `(client_id, perm_code)` | `db/sys-server/changelog/changelog-0.0.sql:50-51` vs `SysmPermission.java:28` | Existing contradiction; must be fixed before adding tenants |
| 5 | `DaoRegisteredClientRepository.save()` is a no-op | `DaoRegisteredClientRepository.java:27-30` | SAS's DCR endpoint `/connect/register` **is open but unusable** (it will blow up) |
| 6 | client secret in plaintext `{noop}` and returned in API responses | `SysOAuthClientServiceImpl.java:38`, `:118-120`; `SysOAuthClientController.java:89` | Must be changed before tenant onboarding |
| 7 | NPE instead of `UsernameNotFoundException` when a user does not exist | `DaoUserDetailsManager.java:20-22` | A missing user yields 500 instead of 401 |
| 8 | Users with `status=0` can still log in | Same as above | Disabled users can log in |
| 9 | Permission filtering is fail-open (no filtering when `clientId == null`) | `SysmPermissionServiceImpl.java:103,118,344,478,531,553`, six `if (clientId != null)` | Missing clientId = all permissions returned. Tenant filtering **must never copy this pattern** |
| 10 | No logical delete, no `BaseEntity` | No `@TableLogic` anywhere | Deletes are physical; `CommonMetaObjectHandler` auto-fill only applies to fields marked `@TableField(fill=...)`, currently only `SysOAuthClient` has them |

---

## 2. Target Model

### 2.1 Choosing Isolation Dimensions

| Dimension | Purpose | Implementation |
|---|---|---|
| `tenant_id` (row-level) | Tenant-private data isolation: users, organizations, roles | MyBatis-Plus tenant interceptor adds conditions automatically |
| `client_id` (existing) | Application/menu ownership, cross-application permission isolation | Already present; service layer enforces the "visibility scope" |

### 2.2 Division of Responsibilities

| Object | Isolation method | Cross-tenant visibility |
|---|---|---|
| `tenant` | Not isolated | Global |
| `sys_oauth_client` | Add `tenant_id` column but **do not** run it through the interceptor | Global (client_id globally unique) |
| `user` / `dept` / `position` / `role` | `tenant_id` + interceptor | Current tenant only |
| `user_position` / `position_role` / `role_perm` / `user_extra_role` | `tenant_id` + interceptor | Current tenant only |
| `permission` | **Do not add `tenant_id`**, no interceptor | Platform permissions global; tenant permissions owned by `client_id` |

### 2.3 Why `permission` Does Not Use Row-Level Isolation

This is the easiest place in the entire design to get wrong.

The platform API permission tree (~150 rows with `client_id = sys-server`, seeded in `changelog-0.0.sql:577-610`) is a **platform capability shared by all tenants**. Tenant users' roles must reference these API permissions — otherwise tenant users cannot call any platform endpoint.

If `permission` had `tenant_id` and went through the interceptor, then:

```
SELECT ... FROM role_perm rp JOIN permission p ON rp.perm_id = p.id
```

The interceptor would add a condition to **every table** in the JOIN → `rp.tenant_id = A AND p.tenant_id = A` → platform API permissions would never be found → **platform-wide authorization would break completely**.

Therefore: **tenant isolation applies to "people" and "organizations", not to "platform capabilities".**

- A tenant's own menu tree → distinguished by `permission.client_id` (tenants register their own clients and hang permissions under their own client)
- The platform's API permission tree → globally shared
- Permissions visible to a tenant = **platform client's permissions ∪ own tenant client's permissions**, hard-enforced at the service layer

> Alternative: copy a platform permission tree for each tenant (`tenant_id` added to permission). Upside: the interceptor can be applied uniformly; downside: ~150 rows per tenant, and every new platform API permission must be synced to all tenants. This can be a later option; this document proceeds with "permission global".

---

## 3. Data Model Changes

### 3.1 Add the `tenant` Table

```sql
-- db/sys-server/changelog/changelog-0.1.sql
--liquibase formatted sql

--changeset abel:202611110900-1 labels:init-tenant context:init-tenant
--comment: tenant table
--rollback DROP TABLE IF EXISTS sys_server.tenant;

create table sys_server.tenant
(
    id          bigint auto_increment primary key,
    tenant_code varchar(50)  not null comment 'tenant code, used for login/routing',
    tenant_name varchar(100) not null,
    status      tinyint default 1 null comment '1 enabled 0 disabled',
    expire_at   datetime null comment 'expiration time, null means permanent',
    remark      varchar(500) null,
    create_time datetime default current_timestamp null,
    constraint tenant_code unique (tenant_code)
) comment 'tenant table';
```

`sys_oauth_client` gains:

```sql
alter table sys_server.sys_oauth_client
    add column tenant_id bigint null comment 'owning tenant id' after client_id;
```

### 3.2 `tenant_id` Distribution

| Table | Add column | Through interceptor | Notes |
|---|---|---|---|
| `tenant` | — | No | Not isolated itself |
| `sys_oauth_client` | ✅ | **No** | Global registry; auth-server has no tenant context when querying it |
| `user` | ✅ | ✅ | |
| `dept` | ✅ | ✅ | |
| `position` | ✅ | ✅ | |
| `role` | ✅ | ✅ | |
| `user_position` | ✅ | ✅ | Join tables must also carry it, otherwise adding conditions to JOINs fails with Unknown column |
| `position_role` | ✅ | ✅ | Same as above |
| `role_perm` | ✅ | ✅ | Same as above |
| `user_extra_role` | ✅ | ✅ | Same as above |
| `permission` | ❌ | ❌ | See 2.3 |

### 3.3 Unique Key Adjustments

| Table | Current | Change to | Reason |
|---|---|---|---|
| `user` | `username` globally unique | `(tenant_id, username)` | Independent namespace within each tenant |
| `dept` | `dept_code` globally unique | `(tenant_id, dept_code)` | |
| `position` | `pos_code` globally unique | `(tenant_id, pos_code)` | |
| `role` | `role_code` globally unique | `(tenant_id, role_code)` | |
| `permission` | `perm_code` globally unique | `(client_id, perm_code)` | Fix issue #4; permission has no tenant isolation, `client_id` already guarantees cross-application uniqueness |

`sys_oauth_client.client_id` currently **has no** unique constraint (`changelog-0.0.sql:129-146`), but the code assumes uniqueness (`SysOAuthClientServiceImpl.java:100-105` checks for duplicates and throws `validation.client.duplicated`). It is recommended to add the unique index while we are here; otherwise concurrent client creation will produce duplicate rows.

### 3.4 MyBatis-Plus Tenant Interceptor

`function/tflow-mybatis-plus/src/main/java/com/tflow/function/mybatisplus/config/MyBatisConfig.java` (currently only has the pagination plugin):

```java
@Bean
@ConditionalOnProperty(name = "tflow.tenant.enabled", havingValue = "true")
public MybatisPlusInterceptor mybatisPlusInterceptor(TenantLineHandler tenantLineHandler) {
    MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
    // the tenant plugin must come before the pagination plugin
    interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(tenantLineHandler));
    interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
    return interceptor;
}
```

Add `function/tflow-mybatis-plus/.../config/TenantLineHandlerImpl.java`:

```java
@Component
public class TenantLineHandlerImpl implements TenantLineHandler {

    @Override
    public Expression getTenantId() {
        Long tenantId = UserUtils.currentTenantId();
        // fail-closed: when no tenant is available, return a value that never matches; never "skip filtering"
        return new LongValue(tenantId == null ? -1L : tenantId);
    }

    @Override
    public String getTenantIdColumn() {
        return "tenant_id";
    }

    @Override
    public boolean ignoreTable(String tableName) {
        // permission: see design document 2.3 — platform capabilities are globally shared, no row-level isolation
        return "tenant".equals(tableName)
                || "sys_oauth_client".equals(tableName)
                || "permission".equals(tableName);
    }
}
```

**Three rules that must be followed:**

1. **fail-closed.** The official MP example uses `new LongValue(1)` — falling back to tenant 1 is fail-open to a real tenant; never copy it. If no tenant is available, return `-1` (no rows found); a 403 is preferable to returning everything.
2. **Order.** The tenant plugin must come before `PaginationInnerInterceptor`, otherwise the count statement and the main query have inconsistent WHERE conditions.
3. **Explicit bypass.** Use `@InterceptorIgnore(tenantLine = "true")` for internal endpoints and platform operations endpoints.

`mybatis-plus-jsqlparser` is already a dependency of `tflow-mybatis-plus`, so nothing needs to be added.

### 3.5 Module Wiring Notes

`tflow-web-core` → `tflow-mybatis-plus`, and all 4 apps depend on `tflow-web-server` → `tflow-web-core`, so **all four apps will pick up the shared `ShardingMyBatisConfig`**.

However, auth-server also has its own `app/tflow-auth/tflow-auth-server/.../config/MybatisConfig.java`:

```java
@MapperScan(value = "com.tflow.app.auth.server.mapper", sqlSessionFactoryRef = "externalSqlSessionFactory")
```

It hand-builds an `externalSqlSessionFactory` (bound to the `sys_server` database) with only the pagination plugin added; it **will not** apply the interceptor beans from the shared `ShardingMyBatisConfig`.

The two `@MapperScan`s (global `com.tflow` vs auth-server-specific) will register auth-server's mappers twice, which is held together by `allow-bean-definition-overriding=true` force-enabled by `BeanOverrideListener`.

> **Conclusion: auth-server should not enable the tenant interceptor** (it only reads the global `sys_oauth_client`, and that table is in `ignoreTable` anyway). Use the `@ConditionalOnProperty` toggle and simply do not configure `tflow.tenant.enabled=true` for auth-server. When adding an interceptor, verify empirically which factory auth-server's mappers are ultimately bound to.

### 3.6 Data Migration (Liquibase)

The `db/README.md` convention: SQL that changes data must include `--rollback`, written in the four-part template "create backup table → back up data → change → rollback SQL".

Migration order (new file `db/sys-server/changelog/changelog-0.1.sql`):

1. Create the `tenant` table and insert the `platform` tenant (id = 1)
2. Add a `tenant_id` column to each table (**nullable first**)
3. Backfill: `UPDATE ... SET tenant_id = 1` (assign all existing admin users, dept/role/position records, 150 permissions, and 4 internal clients to the platform tenant)
4. Change `tenant_id` to `not null`
5. Change unique keys to composite keys
6. Fix the `permission.perm_code` unique key

`db/<schema>/changelog-root.yaml` uses `includeAll: path: changelog`, so the new file is picked up automatically.

---

## 4. Authentication Flow Changes

### 4.1 Current Sequence

```
Tenant app → GET /api/auth-server/oauth2/authorize?client_id=acme-web&...
   ↓ not logged in → LoginUrlAuthenticationEntryPoint("/user/login")
SPA  → POST /api/login   (username, password)      ← only username at this point, no tenant
   ↓ DaoUserDetailsManager → Feign → sys_server.user (username globally unique)
   ↓ password check → session established → 302 back to authorize → code → tenant app
```

`DaoUserDetailsManager` implements Spring's `UserDetailsService` (only one `username` parameter), which cannot carry a tenant; `UserFeignClient.getByUsername` likewise has only one path variable. **The signature of the login step must change.**

### 4.2 Where the Tenant Comes From: Resolving at the authorize Endpoint

At `/api/auth-server/oauth2/authorize`, `client_id` is always in the query parameters (mandated by the OAuth2 spec). At that point, resolve `client_id` → `tenant_id` and write it into the HTTP session.

**Why not reverse-resolve `OAuth2AuthorizationRequest` from SAS's session at login**: that is SAS's internal storage format (attribute names and value structure of `HttpSessionOAuth2AuthorizationRequestRepository`) and breaks across versions. Our own session key is version-independent, debuggable, and loggable.

### 4.3 `TenantResolutionFilter` (New)

Location: `app/tflow-auth/tflow-auth-server/src/main/java/com/tflow/app/auth/server/security/filter/TenantResolutionFilter.java`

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

Register it in auth-server's `authorizationServerSecurityFilterChain`, matching `authorizationServer.getEndpointsMatcher()`, and place it before `UsernamePasswordAuthenticationFilter`.

Accompanying changes: add a `tenantId` field to the `SysOAuthClient` entity (two copies, in auth-server and sys-server); `SysOAuthClientService.getByClientId` returns an object containing `tenantId`.

### 4.4 `TenantAwareAuthenticationProvider` (New)

Because the `UserDetailsService` interface has only one parameter and cannot carry a tenant, **use a custom `AuthenticationProvider` to replace** Spring Boot's auto-configured `DaoAuthenticationProvider` (`InitializeUserDetailsBeanManagerConfigurer` only takes effect when there is no custom provider).

Location: `app/tflow-auth/tflow-auth-server/.../security/provider/TenantAwareAuthenticationProvider.java`

```java
@Component
public class TenantAwareAuthenticationProvider implements AuthenticationProvider {

    private final UserFeignClient userFeignClient;
    private final PasswordEncoder passwordEncoder;

    @Override
    public Authentication authenticate(Authentication authentication) throws AuthenticationException {
        String username = authentication.getName();
        String rawPassword = String.valueOf(authentication.getCredentials());

        Long tenantId = TenantSessionHolder.getTenantId();   // read from session
        if (tenantId == null) {
            throw new BadCredentialsException("validation.tenant.required");
        }

        UserInfo user = userFeignClient.getByUsername(tenantId, username);   // new endpoint
        if (user == null) {
            // do not distinguish "user not found" from "bad password", to avoid leaking whether an account exists in the tenant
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

Once registered, `DaoUserDetailsManager` can be retired entirely (or kept for other `UserDetailsService` callers).

> Password checking uses `passwordEncoder.matches(...)`, corresponding to the `DelegatingPasswordEncoder` in `CommonSecurityConfig.java:23-26`. Existing seed users' passwords are in `{bcrypt}$2a$10$...` format (`changelog-0.0.sql:221-223`) and can be used directly.

### 4.5 New sys-server Endpoint

```
GET /internal/user/tenant/{tenantId}/username/{username}
```

- Implemented in `app/tflow-sys/tflow-sys-server/.../controller/internal/SysUserInternalController.java`
- Contract added to `app/tflow-sys/tflow-sys-client/.../feign/UserFeignClient.java`

**This endpoint uses the platform's own client_credentials token** (`client_only=true`); the tenant comes from the path parameter rather than the token, so:

1. The interceptor must be bypassed with `@InterceptorIgnore(tenantLine = "true")`, and then **`tenant_id = ?` must be explicitly included in the SQL** — an explicit condition is more reliable than an implicit interceptor
2. Must verify that the tenant exists and `status=1`, otherwise return 404
3. Error messages must not reveal "no such user in this tenant"

### 4.6 Fallback Path

Cases where there is no tenant in the session (the user opens the login page directly, without going through authorize):

1. Add an optional `tenant` field (tenant code) to the login form → `TenantAwareAuthenticationProvider` prefers the session, then falls back to the form parameter
2. If neither is present → report `validation.tenant.required`
3. **The platform's own 4 internal clients (`auth-server`/`sys-server`/`bpm-server`/`mfa-server`) belong to the `platform` tenant** → they are resolved automatically when going through the authorize flow; seed data must be backfilled accordingly

### 4.7 Incidental Fixes

- `DaoUserDetailsManager.loadUserByUsername` throws NPE when the user does not exist → `UsernameNotFoundException`
- Users with `status=0` can still log in → add the check
- `AjaxAuthenticationFailureHandler` currently always returns `validation.user.notfound` (`AjaxAuthenticationFailureHandler.java:29`); keep the vague message and do not differentiate by tenant

---

## 5. Token and Context

### 5.1 Add `tenantId` to `AuthUser`

`function/tflow-common/src/main/java/com/tflow/function/common/security/entity/AuthUser.java`:

```java
@Data
public class AuthUser extends User {

    private Long userId;
    private Long tenantId;      // new

    public AuthUser(Long userId, Long tenantId, @Nullable String username,
                    @Nullable String password, Collection<? extends GrantedAuthority> authorities) {
        super(username, password, authorities);
        this.userId = userId;
        this.tenantId = tenantId;
    }
}
```

> The constructor signature change means every call site must be updated: `DaoUserDetailsManager`, `JwtAuthenticationAuthUserConverter`, `InternalAuthenticationFilter`, `LoginAuthenticationSuccessHandler`, and mfa/bpm related code. **This is where compilation errors will be most concentrated in this transformation.**

`InternalAuthentication` (`function/tflow-common/.../security/authentication/InternalAuthentication.java:11-41`) already carries `clientId`; add `tenantId` as well.

### 5.2 Add `currentTenantId()` to `UserUtils`

`function/tflow-common/src/main/java/com/tflow/function/common/security/UserUtils.java`:

```java
public static Long currentTenantId() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth instanceof AuthUserAuthentication a && a.getAuthUser() != null) {
        return a.getAuthUser().getTenantId();
    }
    return null;
}
```

While here, change the bare cast in the existing `currentUserId()` to be null-safe — `InternalAuthentication`'s `authUser` may now be null (`ServiceAuthenticationConverter` passes null when constructing it), which would cause an NPE.

### 5.3 JWT Claim

`app/tflow-auth/tflow-auth-server/src/main/java/com/tflow/app/auth/server/config/JwtConfiguration.java:121-136` is the **only claim injection point**:

```java
@Bean
public OAuth2TokenCustomizer<JwtEncodingContext> tokenCustomizer() {
    return context -> {
        Authentication principal = context.getPrincipal();
        JwtClaimsSet.Builder claims = context.getClaims();

        if (principal.getPrincipal() instanceof AuthUser authUser) {
            claims.claim("user_id", authUser.getUserId());
            claims.claim("tenant_id", authUser.getTenantId());          // new
        } else if (principal instanceof OAuth2ClientAuthenticationToken clientAuth) {
            claims.claim("client_only", true);
            claims.claim("cid", clientAuth.getName());
            claims.claim("tenant_id", clientTenantId);                   // tenant owning the client
        }
    };
}
```

A client token's `tenant_id` is taken from `RegisteredClient`. `RegisteredClient` has no arbitrary metadata field, but `ClientSettings` supports custom settings:

```java
// DaoRegisteredClientRepository
clientBuilder.setSetting("tenant_id", client.getTenantId());
```

### 5.4 Resource Server Side

`function/tflow-security-resource-server/.../converter/JwtAuthenticationAuthUserConverter.java:22-36`:

```java
Long userId = jwt.getClaim("user_id");
Long tenantId = jwt.getClaim("tenant_id");
AuthUser authUser = new AuthUser(userId, tenantId, "empty", null, List.of());
```

### 5.5 Inter-Service Propagation: `X-Tenant-Context`

Fully symmetric with the existing `X-User-Context`, adding a third channel:

| Channel | Producer | Consumer |
|---|---|---|
| `X-User-Context` | `FeignConfig.requestInterceptor` (`function/tflow-open-feign/.../config/FeignConfig.java:103-112`, header written at line 109) | `InternalAuthenticationFilter.java:71-84` |
| **`X-Tenant-Context`** | Same as above | Same as above |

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

> **There are two copies of the constant**: `TokenConstants.java:25` (`tflow-common`) and `Constants.java:4` (`tflow-open-feign`) each spell out the `"X-User-Context"` literal; `TokenConstants`' own comment says the "value must be kept in sync with …". While adding the tenant header, **merge the two into a single place in `tflow-common`**, and do not create a third copy.

> `RestTemplate` currently has **no interceptors at all** (`RestTemplateConfig.java:10-13` is a bare `new RestTemplate()`); calls made through RestTemplate will not carry the tenant. If such calls exist later, this needs to be added.

> mfa-server and bpm-server rely heavily on `X-User-Context` to look up the current user (`SysMfaFactorServiceImpl.java:416,431`, `RuntimeServiceImpl.java:203,303,435,493`); they need tenant context as well.

### 5.6 Complete Token Claim Table

| Claim | Value | Source | Current status |
|---|---|---|---|
| `iss` | `oauth2.server.uri` | SAS `JwtGenerator` | Present, **but nobody validates it** |
| `sub` | User token = username; client token = client_id | SAS | Present |
| `aud` | `[client_id]` (single-element array) | SAS | Present, **not validated** (can be used to plug the hole) |
| `iat`/`nbf`/`exp` | Based on the client's `access_token_validity` | SAS | Present |
| `jti` | Random UUID | SAS | Present |
| `scope` | Granted scope | SAS | Present |
| `user_id` | `AuthUser.getUserId()` | Custom | Present |
| `client_only` | `true` | Custom | Present |
| `cid` | client_id | Custom | Present |
| **`tenant_id`** | Tenant id | Custom | **New** |

> `aud` is automatically set by SAS to `[registeredClient.getClientId()]` — this can be used directly for audience validation, **with no extra issuance logic needed**.

---

## 6. Tenant Onboarding to Unified Authentication

### 6.1 Tenants Register a Client

Add `tenantCode` to `SysOAuthClientController` / `ClientCreateRequest` (only the platform super admin may create clients, or tenant admins may only create within their own tenant).

`client_id` is globally unique → **it is recommended that tenant client_ids carry a tenant prefix** (`acme-web`, `acme-backend`) to avoid name collisions.

At the same time fix issue #3 — add to `DaoRegisteredClientRepository.findByClientId`:

```java
if (client.getStatus() == null || client.getStatus() != 1) {
    return null;   // disabled clients are unusable
}
```

### 6.2 Tenant Resource Servers: Recommended Zero-Change Approach

auth-server already exposes standard OIDC discovery (`/.well-known/openid-configuration`, enabled by default in SAS). **Tenants can simply use the official Spring Boot starter, with one line of configuration:**

```yaml
spring:
  security:
    oauth2:
      resourceserver:
        jwt:
          issuer-uri: https://dev.auth.myservice.xin
```

This automatically performs `iss` validation and fetches the JWKS via discovery. Once tenants obtain the `tenant_id` claim, they can route their own data accordingly.

On our side we must ensure the issuer in discovery matches the actual endpoints — all endpoints are under the `/api/auth-server/oauth2/**` prefix (`AuthorizationServerSettings` hardcoded in `OAuth2AuthorizationServerConfiguration.java:44-54`), and the discovery document lists them faithfully, so this is fine.

### 6.3 Platform's Own Resource Servers: Add issuer / audience Validation

`function/tflow-security-resource-server/.../config/OAuth2ClientConfigurations.java:97-103`:

```java
@Bean
@ConditionalOnMissingBean(JwtDecoder.class)
public JwtDecoder jwtDecoder(RestTemplate restTemplate) {
    NimbusJwtDecoder decoder = NimbusJwtDecoder
            .withJwkSetUri(jwkSetUri)          // add the scheme, no longer hardcode http
            .restOperations(restTemplate)
            .build();
    decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
            new JwtIssuerValidator(issuerUri),  // add iss validation
            new JwtAudienceValidator(allowedAudiences),
            new TenantClaimValidator()));       // tenant_id must be present
    return decoder;
}
```

Note that `jwkSetUri` currently hardcodes `http://` in **5 places**:

- `OAuth2ClientConfigurations.java:55, 69, 100, 111`
- `ResourceServerSecurityConfig.java:162`

A scheme needs to be added (`oauth2.server.scheme`, or simply reuse the scheme from `oauth2.server.uri`).

**Audience allowlist rules:**

- Between internal platform services the grant is client_credentials (`aud` = calling service name), so platform resource servers configure `oauth2.server.audiences: [auth-server, sys-server, bpm-server, mfa-server]`
- A tenant's resource server configures its own client_id → **Tenant A's token (`aud=acme-web`) cannot reach Tenant B's endpoints**

### 6.4 Restore the refresh token Client Binding Check

The commented-out check at `OAuth2RefreshTokenAuthenticationProvider.java:129` must be restored:

```java
if (!registeredClient.getId().equals(authorization.getRegisteredClientId())) {
    throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_GRANT);
}
```

The rationale in the comment at the time was "we need to be able to automatically refresh tokens in multiple applications". **That requirement should be met by "sharing refresh tokens among internal platform clients", not by "opening it up to all clients".**

A compromise: add a field to `SysOAuthClient` specifying "which clients may use my refresh token" (or reuse `additional_information` to store JSON), allow the 4 internal platform clients mutually, and keep strict isolation between tenant clients.

> `additional_information varchar(4096)` is currently not read at all by `DaoRegisteredClientRepository`, making it a zero-cost place to store tenant metadata.

### 6.5 Platform Calling Tenant Services (Reverse Direction, Phase 2)

For our platform to call a tenant's own services, each tenant must register "our platform client", or use `client_credentials` with our client registered by the tenant in sys-server. This is Phase 2 scope.

---

## 7. Permission Model Changes

`ApiAuthorizationManager` (`function/tflow-security-resource-server/.../authorize/ApiAuthorizationManager.java:36-66`) completely ignores the authorities in the JWT and always queries the DB with `(userId, clientName)`. Tenant isolation must land on the DB query path:

```
PermissionFeignClient.checkPermission(userId, clientName, req)
  → checkPermission(userId, tenantId, clientName, req)
```

**`tenantId` is taken from `AuthUser.tenantId` on the resource server side** (from the JWT claim); do not reverse-look it up by userId inside sys-server — that adds an extra IO on every authorization check.

sys-server side changes:

| Location | Change |
|---|---|
| `SysmPermissionServiceImpl.getUserRoleIds(userId)` | Add the tenant condition |
| `SysmPermissionServiceImpl.getPermIdsByRoleIds(roleIds)` | Add the tenant condition |
| `SysmPermissionServiceImpl.getCurrentUserMenuTree(clientId)` | **Validate clientId's tenant ownership**: must belong to the "current tenant" or "platform", otherwise 403 |
| `role_perm` bindings | May only reference platform permissions or permissions of the tenant itself |
| Permission list endpoint | Only return permissions of "platform client ∪ own tenant client" |

> **`getCurrentUserMenuTree`'s clientId comes from a front-end request parameter** — it must be validated, otherwise Tenant A can pass Tenant B's clientId and obtain someone else's menu tree.

---

## 8. Implementation Plan

### Phase 0 — Lay the Foundation (No Behavior Change, Lowest Risk, Do First)

| Change | Files |
|---|---|
| Fix the `perm_code` unique key → `(client_id, perm_code)` | `db/sys-server/changelog/changelog-0.1.sql` |
| Add a unique index on `sys_oauth_client.client_id` | Same as above |
| Enforce `client.status` | `DaoRegisteredClientRepository.java:37-41` |
| Implement `DaoRegisteredClientRepository.save()` | Same as above `:27-30` |
| Add `iss` + `aud` validation, add a scheme to jwkSetUri | `OAuth2ClientConfigurations.java:97-103`, `:55,69,100,111`; `ResourceServerSecurityConfig.java:162` |
| Restore refresh token client binding (with an internal allowlist) | `OAuth2RefreshTokenAuthenticationProvider.java:129` |
| Change client secret to `{bcrypt}`, return it once at creation | `SysOAuthClientServiceImpl.java:38`, `:118-120`; `SysOAuthClientController.java:89` |
| Fix the NPE / add the `status` check | `DaoUserDetailsManager.java:20-22` |

**Verification**: existing login, authorization-code-for-token exchange, token refresh, and internal service calls all pass regression.

### Phase 1 — Tenant Model Implementation (DDL + Entities + Interceptor, Off by Default)

| Change | Files |
|---|---|
| Create the `tenant` table + add `tenant_id` to all tables + composite unique keys + data backfill | `db/sys-server/changelog/changelog-0.1.sql` |
| Add `tenantId` to entities | 8 `Sysm*` entities (sys-server) + 2 `SysOAuthClient` (auth-server, sys-server) |
| `TenantLineHandlerImpl` + interceptor (with a toggle) | `function/tflow-mybatis-plus/.../config/` |
| Tenant management CRUD (platform super admin) | `app/tflow-sys/tflow-sys-server/.../controller/SysTenantController.java` (new) |

**Verification**: with `tflow.tenant.enabled` off, behavior is exactly as before the transformation; with it on, existing data (all under the platform tenant) can still be queried normally.

### Phase 2 — Authentication Flow Carries the Tenant (Core)

| Change | Files |
|---|---|
| `TenantResolutionFilter` (new) | `app/tflow-auth/tflow-auth-server/.../security/filter/` |
| `TenantAwareAuthenticationProvider` (new) | `app/tflow-auth/tflow-auth-server/.../security/provider/` |
| New sys-server internal endpoint + Feign contract | `SysUserInternalController`, `ExternalUserFeignClient` |
| `AuthUser.tenantId` + `UserUtils.currentTenantId()` | `function/tflow-common/.../security/` |
| JWT `tenant_id` claim | `JwtConfiguration.java:121-136`; `DaoRegisteredClientRepository` |
| Resource server reads `tenant_id` | `JwtAuthenticationAuthUserConverter.java:22-36` |
| `X-Tenant-Context` propagation | `FeignConfig.java:103-112`; `InternalAuthenticationFilter.java:71-84`; `TokenConstants` |
| Permission queries carry the tenant | `SysmPermissionServiceImpl`; `PermissionFeignClient` |
| **Enable `tflow.tenant.enabled=true`** | `application-local.yml` / Nacos config of each app |

**Verification**: create two tenants with one user each; after cross-login, neither can see the other's data.

### Phase 3 — Tenant Onboarding

- Client management API carries `tenantCode`
- Backfill `sys_oauth_client.tenant_id` (4 internal clients → platform)
- Write the external "Tenant Onboarding Guide": issuer-uri setup, PKCE requirements, semantics of the `tenant_id` claim, audience rules, and the client credential issuance process

### Phase 4 — Remaining Services

- **mfa**: add `tenant_id` to `sys_mfa_factor` / `sys_mfa_factor_template` / `sys_mfa_audit_log` (MFA factors are bound to users, so they must follow the tenant)
- **bpm**: Flowable natively has a `TENANT_ID_` column and accepts `tenantId`; add `tenant_id` to `sys_flow_definition` / `sys_flow_version` / `sys_form` / `sys_flow_instance` / `sys_flow_task`
- Audit logs carry `tenant_id`

---

## 9. Risks and Pitfalls

1. **Order of the tenant plugin and pagination plugin** — tenant first, pagination second; reversed, the count statement and the main query conditions disagree.
2. **Must be fail-closed** — when no tenant is available, return a value that never matches; do not copy MP's official example of "falling back to tenant 1".
3. **`@InterceptorIgnore` used in the wrong place** — forgetting to bypass an internal endpoint yields 404/empty results; conversely, forgetting to bypass where required causes privilege escalation. Suggested check rule: **every `/internal/**` endpoint must carry this annotation**.
4. **Join tables must also have a `tenant_id` column** — MP's tenant interceptor adds a condition to every table in a JOIN; a missing column in a join table immediately raises Unknown column.
5. **Thread pools / `@Async` lose context** — `SecurityContextHolder` defaults to `MODE_THREADLOCAL`; in async tasks the tenant is null → no data can be found. Use `DelegatingSecurityContextExecutor`, or pass tenantId explicitly as a parameter.
6. **Cache keys must include the tenant** — `SysOAuthClientServiceImpl.clientIdCache` (`:31`), and any business caches in Ehcache.
7. **Excel import/export** — `SysmUserServiceImpl.exportUsers()` exports everything and the interceptor will filter it automatically (a good thing); but `importUsers` must validate the target tenant — a file belonging to Tenant A must not be imported into Tenant B.
8. **Login error messages** — once `username` is unique only within a tenant, do not distinguish "no such user in this tenant" from "bad password"; keep a uniform vague message.
9. **`client_secret` is currently plaintext `{noop}` and is returned in API responses** — it must be changed to `{bcrypt}` and returned only once at creation before tenant onboarding.
10. **Do not mix up the three "id"s**:
    - `permission.client_id` = frontend application/menu ownership
    - `sys_oauth_client.tenant_id` = tenant ownership
    - `user.tenant_id` = data ownership
11. **The `AuthUser` constructor signature change** is where compilation errors concentrate — `DaoUserDetailsManager`, `JwtAuthenticationAuthUserConverter`, `InternalAuthenticationFilter`, `LoginAuthenticationSuccessHandler`, and mfa/bpm related code all need changes.
12. **`tflow-web-core` is not an auto-configuration** — there is no `AutoConfiguration.imports`; everything relies on each app's `@ComponentScan("com.tflow")`. New `@Component`s will be scanned; but a new `@Configuration` placed inside `tflow-web-core` takes effect in all four apps — confirm this is intended.
13. **Feign client's client_id is hardcoded as `spring.application.name`** — in `OAuth2ClientConfigurations.java:42-74`, the `ClientRegistration` clientId is the app name. After tenants register their own clients, tenant services using `tflow-security-resource-server` will be forced to use the app name as client_id; this module needs rework, or tenants should use the official starter (see 6.2).

---

## 10. Open Questions

1. Is the judgment that **`permission` does not use row-level isolation** accepted? If accepted, "tenant-visible permissions = platform client ∪ own tenant client" must be hard-enforced at the service layer (Phase 2 work).
2. **Does the platform super admin need to view data across tenants?** If so, an "act as a tenant" capability is required, which is far from trivial. Suggestion: Phase 1 uses single-tenant views only; cross-tenant queries go through a separate operations endpoint.
3. **Should tenant clients allow self-service registration** (via SAS DCR `/connect/register`)? Suggestion: platform approval first (Phase 3), self-service in phase 2. If implemented, `DaoRegisteredClientRepository.save()` must be implemented first (issue #5).

---

## Appendix A: Current-State Code Index

| Concern | File |
|---|---|
| Authorization server filter chains | `app/tflow-auth/tflow-auth-server/.../config/OAuth2AuthorizationServerWebSecurityConfiguration.java` (auth chain `:72-121`, MFA chain `:130-144`, login chain `:153-177`) |
| Endpoint paths / issuer / client repo | `app/tflow-auth/tflow-auth-server/.../config/OAuth2AuthorizationServerConfiguration.java` (issuer `:21-31`, endpoints `:44-54`, repo bean `:62-65`) |
| JWT signing key + claim customization | `app/tflow-auth/tflow-auth-server/.../config/JwtConfiguration.java` (jwkSource `:69-85`, tokenGenerator `:87-97`, jwtDecoder `:100-103`, tokenCustomizer `:121-136`), `config/JwkProperties.java` |
| PasswordEncoder / UserDetailsService | `app/tflow-auth/tflow-auth-server/.../config/CommonSecurityConfig.java` (`:16-21` / `:23-26` / `:28-31`) |
| Dual data sources | `app/tflow-auth/tflow-auth-server/.../config/DatasourceConfig.java` (primary `:14-19`, external `:21-25`) |
| auth-server-specific SqlSessionFactory | `app/tflow-auth/tflow-auth-server/.../config/MybatisConfig.java` (`:17`, `:21-31`) |
| Client lookup | `app/tflow-auth/tflow-auth-server/.../security/repository/DaoRegisteredClientRepository.java` (save no-op `:27-30`, findByClientId `:37-78`) |
| User lookup | `app/tflow-auth/tflow-auth-server/.../security/repository/DaoUserDetailsManager.java` (`:14-23`) |
| Login handlers | `app/tflow-auth/tflow-auth-server/.../security/handler/{LoginAuthenticationSuccessHandler,OAuth2AuthenticationSuccessHandler,AjaxAuthenticationFailureHandler}.java` |
| MFA gate | `app/tflow-auth/tflow-auth-server/.../security/mfa/MfaAuthorizationManager.java:47-89` |
| refresh token patch | `app/tflow-auth/tflow-auth-server/.../security/provider/OAuth2RefreshTokenAuthenticationProvider.java:129` |
| Resource server main chain | `function/tflow-security-resource-server/.../config/ResourceServerSecurityConfig.java` (appName `:67-68`, oauth2ResourceServer `:160-169`, filters `:179-191`, internal chain `:196-222`) |
| JwtDecoder / ClientRegistration | `function/tflow-security-resource-server/.../config/OAuth2ClientConfigurations.java` (registrations `:42-74`, jwtDecoder `:97-103`) |
| claim → Authentication | `function/tflow-security-resource-server/.../converter/JwtAuthenticationAuthUserConverter.java:22-36`, `converter/ServiceAuthenticationConverter.java:37-70` |
| Internal service authentication filter | `function/tflow-security-resource-server/.../filter/InternalAuthenticationFilter.java:69-84` |
| Authorization decisions | `function/tflow-security-resource-server/.../authorize/ApiAuthorizationManager.java:36-66` |
| Common authentication types | `function/tflow-common/.../security/entity/AuthUser.java`, `.../authentication/*`, `.../constant/TokenConstants.java:25`, `.../security/UserUtils.java` |
| Feign context propagation | `function/tflow-open-feign/.../config/FeignConfig.java:103-112`, `.../config/Constants.java:4` |
| MyBatis-Plus configuration | `function/tflow-mybatis-plus/.../config/MyBatisConfig.java:14-33`, `.../handler/CommonMetaObjectHandler.java:12-22` |
| sys-server permission service | `app/tflow-sys/tflow-sys-server/.../service/impl/SysmPermissionServiceImpl.java` (clientId filtering `:103,118,344,478,531,553`) |
| sys-server client service | `app/tflow-sys/tflow-sys-server/.../service/impl/SysOAuthClientServiceImpl.java` (cache `:31`, secret `:38`, duplicate check `:100-105`, update `:118-120`) |
| DDL | `db/sys-server/changelog/changelog-0.0.sql` (dept `:17`, permission `:36`, position `:60`, role `:84`, position_role `:95`, role_perm `:112`, sys_oauth_client `:129`, user `:148`, user_extra_role `:174`, user_position `:192`; admin seed `:221-223`, client seed `:239-266`, client:api permissions `:577-610`)<br>`db/auth-server/changelog/changelog-0.1.sql:16-52` (`oauth2_authorization`) |

## Appendix B: How to Verify the Conclusions in This Document

All "current state" conclusions in this document were verified by commands, not guessed:

- Zero hits for tenant-related code: `grep -rn "TenantLineInnerInterceptor\|TenantLineHandler\|InterceptorIgnore" --include="*.java"` → no output
- No issuer validation: `grep -rn "JwtValidator\|setJwtValidator\|IssuerValidator" --include="*.java"` → no output
- No logical delete / BaseEntity: `grep -rn "@TableLogic\|class BaseEntity" --include="*.java"` → no output
- jwkSetUri hardcodes http: 5 hits (`OAuth2ClientConfigurations.java:55,69,100,111`, `ResourceServerSecurityConfig.java:162`)
- refresh token client binding check commented out: `OAuth2RefreshTokenAuthenticationProvider.java:129`
- Permission filtering fail-open: 6 `wrapper.eq(SysmPermission::getClientId, clientId)` (`SysmPermissionServiceImpl.java:103,118,344,478,531,553`)
- Two copies of the `X-User-Context` constant: `TokenConstants.java:25` and `Constants.java:4`
- Dependency chain: `tflow-web-core` → `tflow-mybatis-plus`; 4 apps → `tflow-web-server` → `tflow-web-core`
