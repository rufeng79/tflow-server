package com.tflow.example.internalapp.server.demo;

/**
 * 权限示例用到的全部权限码 —— 示例里的「单一真相」，前端
 * {@code src/access/permissionCodes.ts} 必须与它保持同名。
 *
 * <p><b>命名规范</b>：{@code <module>:<resourceType>:<action>}
 * <ul>
 *   <li>module：业务模块。这里用应用名 {@value #MODULE}，与已有的
 *       {@code internal-app:api:hello} 保持一致</li>
 *   <li>resourceType：{@code menu} 菜单 / {@code button} 按钮 / {@code api} 接口 / {@code data} 数据</li>
 *   <li>action：具体动作</li>
 * </ul>
 *
 * <p><b>四类码的分工</b>（这正是这四个层级的区别）：
 * <ol>
 *   <li>{@link #MENU_TICKET} —— 只决定「侧边栏里有没有这个菜单」。
 *       由 sys-server 组装菜单树时按角色过滤，前端不用自己判断。</li>
 *   <li>{@link #BUTTON_TICKET_CREATE} 等三个 —— 只决定「页面上的按钮显不显示」。
 *       前端 {@code useAccess()} 消费。<b>它不是安全边界</b>：按钮藏了，接口照样能被直接调。</li>
 *   <li>{@link #API_TICKET_LIST} 等五个 —— 后端 {@code @PreAuthorize} 校验，这才是真正的闸门。
 *       校验时到 sys-server 查「当前用户有没有本 client 下的这条权限」。</li>
 *   <li>{@link #DATA_TICKET_LIST} —— 数据权限。标在 Mapper 上，
 *       由 {@code DataPermissionHandler} 把「当前用户在这条权限上的数据范围」翻译成 SQL 条件。</li>
 * </ol>
 *
 * <p><b>为什么两个示例应用的码前缀不同：</b>{@code sys_permission} 的唯一键是
 * {@code (tenant_id, perm_code)} —— 同一个租户下 code 不能重复。所以即使权限按
 * {@code client_id} 隔离查询，两个应用挂在同一个租户时也必须用不同前缀
 * （{@code internal-app:...} / {@code external-app:...}），否则插不进去。
 */
public final class DemoPermission {

    /**
     * 本示例应用的应用名 —— 同时也是 OAuth 的 client_id 字符串，
     * 也就是 sys-server 侧「权限 / 菜单」的归属 client。
     *
     * <p>必须与 {@code spring.application.name} 完全一致，否则
     * {@code @PreAuthorize} 会拿着错误的 client 去查权限（结果全是 false）。
     */
    public static final String APP_NAME = "internal-app-server";

    /**
     * 权限码前缀 —— 与 {@link #APP_NAME} 的语义一致但更短，和已有的
     * {@code internal-app:api:hello} 保持同一套写法。
     */
    public static final String MODULE = "internal-app";

    // ---------------------------------------------------------------- 菜单

    /**
     * 菜单码 —— 「权限示例 / 工单」这一页。
     *
     * <p>在 sys-server 的「权限管理」里建一条 {@code perm_type = menu}、
     * {@code path = /demo/ticket}、{@code component = ./demo/ticket} 的记录。
     * 用户所属角色拿到这条权限后，{@code GET /api/{APP_NAME}/menus} 才会把这一页吐出来。
     */
    public static final String MENU_TICKET = MODULE + ":menu:ticket";

    // ---------------------------------------------------------------- 按钮

    /**
     * 「新建工单」按钮 —— 前端按它决定按钮显不显示
     */
    public static final String BUTTON_TICKET_CREATE = MODULE + ":button:ticketCreate";

    /**
     * 「编辑工单」按钮
     */
    public static final String BUTTON_TICKET_UPDATE = MODULE + ":button:ticketUpdate";

    /**
     * 「删除工单」按钮
     */
    public static final String BUTTON_TICKET_DELETE = MODULE + ":button:ticketDelete";

    // ---------------------------------------------------------------- 接口

    /**
     * 列表接口 —— {@code GET /api/{APP_NAME}/demo/tickets}
     */
    public static final String API_TICKET_LIST = MODULE + ":api:ticketList";

    /**
     * 详情接口 —— {@code GET /api/{APP_NAME}/demo/tickets/{id}}
     */
    public static final String API_TICKET_VIEW = MODULE + ":api:ticketView";

    /**
     * 新建接口 —— {@code POST /api/{APP_NAME}/demo/tickets}
     */
    public static final String API_TICKET_CREATE = MODULE + ":api:ticketCreate";

    /**
     * 修改接口 —— {@code PUT /api/{APP_NAME}/demo/tickets/{id}}
     */
    public static final String API_TICKET_UPDATE = MODULE + ":api:ticketUpdate";

    /**
     * 删除接口 —— {@code DELETE /api/{APP_NAME}/demo/tickets/{id}}
     */
    public static final String API_TICKET_DELETE = MODULE + ":api:ticketDelete";

    // ---------------------------------------------------------------- 数据

    /**
     * 数据权限码 —— 标在 {@code DemoTicketMapper} 上，
     * 决定「列表 / 详情能查到哪些部门的数据」。
     *
     * <p>它本身<b>不控制接口能不能调</b>（那是 {@link #API_TICKET_LIST} 的事），
     * 只把查询结果收窄。要让它生效，还需要在 sys-server 里：
     * <ol>
     *   <li>建一条 {@code perm_type = data} 的权限（就是这个 code）</li>
     *   <li>把这条权限授给某个角色</li>
     *   <li>在「岗位-角色」或「用户额外角色」上给这个角色配 {@code data_scope}
     *       （COMPANY / SUBSIDIARY / TOP_DEPT / DEPT / SELF）</li>
     * </ol>
     * 三步缺任意一步，解析结果都是 {@code null} —— 拦截器会当作「没配」直接放行，
     * 所以「加了注解但没生效」通常是第 2 / 3 步漏了。
     */
    public static final String DATA_TICKET_LIST = MODULE + ":data:ticketList";

    private DemoPermission() {
    }
}
