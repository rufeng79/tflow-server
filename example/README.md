# Permission Example (internal-app / external-app)

[中文](README.zh.md)

The two sample applications demonstrate the same permission system, each with complete examples of all **four layers**:

| Layer | Purpose | Backend implementation | Frontend implementation |
| --- | --- | --- | --- |
| Page menu (menu) | Whether the item appears in the sidebar | `sys_permission.perm_type = 'menu'`, menu tree assembled by sys-server | `GET /api/{app}/menus` → `buildMenuRoutes` |
| Button (button) | Whether a button is displayed | None (the backend does not validate button codes) | `useAccess()` / `<Access>` |
| API (api) | Whether an API can be called | `@PreAuthorize("hasAuthority('...')")` | A call to it returns 403 |
| Data (data) | Which departments' data can be queried | `@DataPerm` on the Mapper | List results are silently narrowed |

Key premise: **only api and data are security boundaries**. Menu codes and button codes only affect the user experience —
hiding a button does not prevent the API from being called directly, so every API must carry its own `@PreAuthorize`.

## Permission Codes

The two applications use different code prefixes (`internal-app:` / `external-app:`), because
the unique key of `sys_permission` is `(tenant_id, perm_code)`; a code cannot be duplicated within the same tenant.

```
{prefix}:menu:ticket                 Menu: Permission Example · Ticket
{prefix}:button:ticketCreate         Button: Create
{prefix}:button:ticketUpdate         Button: Edit
{prefix}:button:ticketDelete         Button: Delete
{prefix}:api:ticketList              API: GET    /demo/tickets
{prefix}:api:ticketView              API: GET    /demo/tickets/{id}
{prefix}:api:ticketCreate            API: POST   /demo/tickets
{prefix}:api:ticketUpdate            API: PUT    /demo/tickets/{id}
{prefix}:api:ticketDelete            API: DELETE /demo/tickets/{id}
{prefix}:data:ticketList             Data: data scope for the list / details
```

The single source of truth on the backend is `.../server/demo/DemoPermission.java`;
on the frontend it is `src/access/permissionCodes.ts`. Both sides use the same names; changing one requires syncing the other.

## Backend Structure

```
server/demo/
├── DemoPermission.java                 Permission code constants (all four kinds live here)
├── entity/DemoTicket.java              Ticket entity: tenant_id / dept_id / create_by are the permission-critical columns
├── mapper/DemoTicketMapper.java        ★ Data permission: @DataPerm on query methods
├── dto/…                               Request and response DTOs
├── service/DemoTicketService.java      Pure business logic, no permission checks
├── service/impl/DemoTicketServiceImpl  Queries once by data scope before write operations
└── controller/DemoTicketController.java ★ API permission: one @PreAuthorize per method
    controller/PermissionProfileController.java  Self-check endpoint for "who I am + my data scope"
```

### How Data Permission Takes Effect

```
@PreAuthorize / @DataPerm
        │
        ├─ api  → ApiAuthorizationManager → sys-server /permissions/check
        │                                   (locate the client by spring.application.name)
        └─ data → RemoteDataPermProvider  → sys-server /data-perm/…
                     │
                     └→ DataPermissionInterceptor rewrites the scope into SQL conditions:
                         SELF      → create_by = current user
                         DEPT and broader → dept_id IN (resolved department ids)
```

Three places are most often missed; missing any of them shows up as "the annotation didn't take effect":

1. The permission code was never created (or was created with `perm_type = 'button'` instead of `'data'`)
2. The permission was not granted to the role (no row in `sys_role_perm`)
3. The role has no data scope configured (`sys_post_role.data_scope` is empty / the user has no active post)

If any condition is not met, the resolution result is `null`, and the interceptor lets the query through ("no configuration = no restriction").

### Why Write Operations Need an Extra Query

Data permission applies only to **queries**. If only the list is annotated, a user cannot see other users' data,
but can still `PUT / DELETE` it directly by knowing the id. Therefore
`DemoTicketServiceImpl` calls `selectTicketInScope(id)` before every update / delete
(also annotated with `@DataPerm`) and returns "not found or no access" if nothing is found.

## Frontend Structure

```
src/access/permissionCodes.ts   Constants for all four kinds of permission codes + ALL_PERMISSION_CODES (for batch checks)
src/access.ts                   code → boolean fields of useAccess()
src/services/demo/tickets.ts    Ticket API client
src/pages/demo/ticket/          Menu + button + data permission example (list page)
src/pages/demo/guard/           API permission self-check page (probe one by one, observe 403)
config/routes.ts                /demo menu and route-level access
```

- Menu: `getInitialState` in `app.tsx` fetches `GET /api/{app}/menus`,
  and `buildMenuRoutes` converts it into ProLayout routes; falls back to `config/routes.ts` if unavailable.
- Button: `const access = useAccess()` → `access.canCreateDemoTicket`.
- API: the page makes no prior check; whether permission exists is decided by the 403 after clicking
  (`useAccess` only saves one invalid request).
- Data: no prior check either; the number of list rows simply decreases. See the self-check page for the current scope.

## Running It

```bash
# 1. Create tables in the business database (bpm_server)
mysql -uroot -p bpm_server < example/db/01-bpm-demo-ticket.sql

# 2. Grant permissions in the sys database (first edit @tenant_id / @demo_user_id at the top of the script)
mysql -uroot -p sys_server < example/db/02-sys-demo-permission.sql

# 3. Start the services: nacos / sys-server / auth-server must be running first (permission checks go through Feign)
#    Build (-am is required; a single module fails to resolve ${revision})
mvn -o -pl example/tflow-internal-app/tflow-internal-app-server -am -DskipTests package
mvn -o -pl example/tflow-external-app/tflow-external-app-server -am -DskipTests package

java -jar example/tflow-internal-app/tflow-internal-app-server/target/tflow-internal-app-server-*.jar \
     --spring.profiles.active=dev
java -jar example/tflow-external-app/tflow-external-app-server/target/tflow-external-app-server-*.jar \
     --spring.profiles.active=dev

# 4. Start the frontends (the two UIs are independent)
#    The dev section of config/proxy.ts already proxies /api/{app} to 19006 / 19007 respectively
cd example/tflow-internal-app/tflow-internal-app-ui && npm run dev
cd example/tflow-external-app/tflow-external-app-ui && npm run dev
```

Ports: internal-app-server = 19006, external-app-server = 19007.

You can also skip the scripts and configure everything in the sys-server admin UI:
create 9 entries under "Permission Management" → create a role under "Role Management" and select those 9 entries → assign a post to the user under "User Management",
then select the role under "Post–Role" and set the data scope.

## How to Verify All Four Layers Take Effect

| To verify | Action | Expected result |
| --- | --- | --- |
| Menu | Remove `{prefix}:menu:ticket` from the role and log in again | "Permission Example · Ticket" no longer appears in the sidebar |
| Button | Remove `{prefix}:button:ticketCreate` | The "Create" button disappears (the other buttons remain) |
| API | Remove `{prefix}:api:ticketList` and refresh the page | The list request returns 403, an error page/message appears; clicking "Probe" on the self-check page also shows 403 |
| API ≠ button | Remove only `{prefix}:api:ticketCreate`, keep the button code | The button remains, but clicking it yields 403 — this is exactly why "a button code is not a security boundary" |
| Data | Change the data scope to `SELF` | The list contains only tickets created by the current user; the self-check page shows level = SELF |
| Data | Change the data scope to `COMPANY` | The list shows the whole company; with `DEPT` it shows only the current department |

If the frontend does not change after permissions are updated: log in again (menus and permissions are fetched in `getInitialState`);
data permission takes effect immediately (it is recalculated on every query).

## Differences Between the Two Applications

| | internal-app | external-app |
| --- | --- | --- |
| Integration | Internal resource server (`tflow-security-internal-resource-server`) | External resource server (`tflow-security-external-resource-server`) |
| Tenant source | Parsed from the request Host | Fixed `oauth2.tenant.code` |
| Login entry | `/api/auth-server/oauth2/authorization/...` (same domain) | `https://{oauth2.server.domain.login}` |

The permission system itself is identical: both locate the client by `spring.application.name`,
and both use the same set of `@PreAuthorize` / `@DataPerm`. The only difference is "how a request is recognized as belonging to a given tenant".
