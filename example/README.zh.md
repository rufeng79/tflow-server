# 权限示例（internal-app / external-app）

[English](README.md)

两个示例应用演示同一套权限体系，各包含**四个层级**的完整示例：

| 层级 | 作用 | 后端落点 | 前端落点 |
| --- | --- | --- | --- |
| 页面菜单 menu | 侧边栏里有没有这一项 | `sys_permission.perm_type = 'menu'`，由 sys-server 组装菜单树 | `GET /api/{app}/menus` → `buildMenuRoutes` |
| 按钮 button | 按钮显不显示 | 无（后端不校验按钮码） | `useAccess()` / `<Access>` |
| 接口 api | 接口能不能调 | `@PreAuthorize("hasAuthority('...')")` | 调用了会拿到 403 |
| 数据 data | 能查到哪些部门的数据 | Mapper 上的 `@DataPerm` | 列表结果被静默收窄 |

关键前提：**只有 api 和 data 是安全边界**。菜单码和按钮码只影响体验 ——
把按钮藏起来之后，接口仍然可以被直接调用，所以每个接口都要自己挂 `@PreAuthorize`。

## 权限码

两个应用的码前缀不同（`internal-app:` / `external-app:`），因为
`sys_permission` 的唯一键是 `(tenant_id, perm_code)`，同一租户下 code 不能重复。

```
{prefix}:menu:ticket                菜单：权限示例 · 工单
{prefix}:button:ticketCreate        按钮：新建
{prefix}:button:ticketUpdate        按钮：编辑
{prefix}:button:ticketDelete        按钮：删除
{prefix}:api:ticketList             接口：GET    /demo/tickets
{prefix}:api:ticketView             接口：GET    /demo/tickets/{id}
{prefix}:api:ticketCreate           接口：POST   /demo/tickets
{prefix}:api:ticketUpdate           接口：PUT    /demo/tickets/{id}
{prefix}:api:ticketDelete           接口：DELETE /demo/tickets/{id}
{prefix}:data:ticketList            数据：列表 / 详情的数据范围
```

后端的单一真相在 `.../server/demo/DemoPermission.java`；
前端的单一真相在 `src/access/permissionCodes.ts`。两边同名，改一处要同步另一处。

## 后端结构

```
server/demo/
├── DemoPermission.java                 权限码常量（四类都在这里）
├── entity/DemoTicket.java              工单实体：tenant_id / dept_id / create_by 三列是权限关键
├── mapper/DemoTicketMapper.java        ★ 数据权限：@DataPerm 标在查询方法上
├── dto/…                               入参出参
├── service/DemoTicketService.java      纯业务，不放权限判断
├── service/impl/DemoTicketServiceImpl  写操作前先按数据权限查一次
└── controller/DemoTicketController.java ★ 接口权限：每个方法一个 @PreAuthorize
    controller/PermissionProfileController.java  「我是谁 + 我的数据范围」自检端点
```

### 数据权限怎么生效

```
@PreAuthorize / @DataPerm
        │
        ├─ api  → ApiAuthorizationManager → sys-server /permissions/check
        │                                   （按 spring.application.name 定位 client）
        └─ data → RemoteDataPermProvider  → sys-server /data-perm/…
                     │
                     └→ DataPermissionInterceptor 把范围改写成 SQL 条件：
                         SELF      → create_by = 当前用户
                         DEPT 及更宽 → dept_id IN (解析出来的部门 id)
```

三个地方最容易漏，漏了都表现为「注解没生效」：

1. 权限码没建（或建成了 `perm_type = 'button'` 而不是 `'data'`）
2. 权限没授给角色（`sys_role_perm` 没这行）
3. 角色没配数据范围（`sys_post_role.data_scope` 为空 / 用户没有在职岗位）

任一条件不满足，解析结果就是 `null`，拦截器按「没配＝没限制」放行。

### 写操作为什么要额外查一次

数据权限只作用于**查询**。如果只给列表标注解，用户虽然看不见别人的数据，
但只要知道 id 就能直接 `PUT / DELETE` 改别人的数据。所以
`DemoTicketServiceImpl` 在改 / 删之前都先走 `selectTicketInScope(id)`
（同样带 `@DataPerm`），查不到就返回「不存在或无权访问」。

## 前端结构

```
src/access/permissionCodes.ts   四类权限码常量 + ALL_PERMISSION_CODES（批量校验用）
src/access.ts                   code → useAccess() 的布尔字段
src/services/demo/tickets.ts    工单接口
src/pages/demo/ticket/          菜单 + 按钮 + 数据权限示例（列表页）
src/pages/demo/guard/           接口权限自检页（逐个探测，看 403）
config/routes.ts                /demo 菜单与路由级 access
```

- 菜单：`app.tsx` 的 `getInitialState` 拉 `GET /api/{app}/menus`，
  `buildMenuRoutes` 转成 ProLayout 的 route；拿不到时回退到 `config/routes.ts`。
- 按钮：`const access = useAccess()` → `access.canCreateDemoTicket`。
- 接口：页面不做事先判断，「有没有权限」由点击后的 403 说话
  （`useAccess` 只是省一次无效请求）。
- 数据：不做事先判断，列表条数会直接变少；想知道当前范围看自检页。

## 跑起来

```bash
# 1. 业务库建表（bpm_server）
mysql -uroot -p bpm_server < example/db/01-bpm-demo-ticket.sql

# 2. sys 库授权（先改脚本顶部的 @tenant_id / @demo_user_id）
mysql -uroot -p sys_server < example/db/02-sys-demo-permission.sql

# 3. 起服务：nacos / sys-server / auth-server 要先跑起来（权限校验要 Feign 过去）
#    打包（-am 是必须的，单模块会因 ${revision} 解析失败）
mvn -o -pl example/tflow-internal-app/tflow-internal-app-server -am -DskipTests package
mvn -o -pl example/tflow-external-app/tflow-external-app-server -am -DskipTests package

java -jar example/tflow-internal-app/tflow-internal-app-server/target/tflow-internal-app-server-*.jar \
     --spring.profiles.active=dev
java -jar example/tflow-external-app/tflow-external-app-server/target/tflow-external-app-server-*.jar \
     --spring.profiles.active=dev

# 4. 起前端（两个 UI 各自独立）
#    config/proxy.ts 的 dev 段已经把 /api/{app} 代理到各自的 19006 / 19007
cd example/tflow-internal-app/tflow-internal-app-ui && npm run dev
cd example/tflow-external-app/tflow-external-app-ui && npm run dev
```

端口：internal-app-server = 19006，external-app-server = 19007。

也可以不用脚本，直接在 sys-server 的管理界面上配一遍：
「权限管理」新建 9 条 → 「角色管理」建角色并勾选这 9 条 → 「用户管理」给用户分配岗位、
在「岗位-角色」里选角色并设置数据范围。

## 怎么验证四层都生效

| 想验证 | 操作 | 预期 |
| --- | --- | --- |
| 菜单 | 去掉角色的 `{prefix}:menu:ticket`，重新登录 | 侧边栏不再出现「权限示例 · 工单」 |
| 按钮 | 去掉 `{prefix}:button:ticketCreate` | 「新建」按钮消失（其余按钮还在） |
| 接口 | 去掉 `{prefix}:api:ticketList`，刷新页面 | 列表请求 403，错误页/提示出现；自检页点「探测」也能看到 403 |
| 接口 ≠ 按钮 | 只去掉 `{prefix}:api:ticketCreate`，留着按钮码 | 按钮还在，点下去 403 —— 这就是「按钮码不是安全边界」 |
| 数据 | 数据范围改成 `SELF` | 列表只剩自己创建的工单；自检页显示 level = SELF |
| 数据 | 数据范围改成 `COMPANY` | 列表能看整个公司；换成 `DEPT` 只看本部门 |

改完授权后如果前端没变化：重新登录一次（菜单和权限在 `getInitialState` 里拉的），
数据权限则立即生效（每次查询都现算）。

## 两个应用的差异

| | internal-app | external-app |
| --- | --- | --- |
| 接入方式 | 内部资源服务器（`tflow-security-internal-resource-server`） | 外部资源服务器（`tflow-security-external-resource-server`） |
| 租户来源 | 请求 Host 解析 | 固定的 `oauth2.tenant.code` |
| 登录入口 | `/api/auth-server/oauth2/authorization/...`（同域） | `https://{oauth2.server.domain.login}` |

权限体系本身完全相同：都靠 `spring.application.name` 定位 client，
都走同一套 `@PreAuthorize` / `@DataPerm`。差异只在「怎么认出这个请求属于哪个租户」。
