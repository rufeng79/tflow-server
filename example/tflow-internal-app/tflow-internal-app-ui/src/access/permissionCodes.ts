/**
 * 权限码常量 — 前后端门控的单一真相。
 *
 * 命名规范：`<module>:<resourceType>:<action>`
 * - module: 业务模块，这里是应用代号 `internal-app`（与后端 `DemoPermission.MODULE` 一致）
 * - resourceType: menu / button / api / data
 * - action: view / create / update / delete / ...
 *
 * 四类的分工（和后端示例一一对应）：
 * - menu   → 侧边栏里有没有这一项（sys-server 组装菜单树时过滤，前端不用判断）
 * - button → 按钮显不显示（前端 useAccess 消费，**不是**安全边界）
 * - api    → 接口能不能调（后端 @PreAuthorize 校验，调用方会拿到 403）
 * - data   → 列表能查到哪些部门的数据（后端 @DataPerm 改写 SQL，前端看不到痕迹）
 *
 * 真实后端契约见 `docs/API.md` §6.9 POST /api/${APP_NAME}/permissions/check。
 */

/** 本应用的权限码前缀 —— 必须与后端 `DemoPermission.MODULE` 完全一致 */
export const MODULE = 'internal-app' as const;

/** 菜单码（对应 config/routes.ts 中需要登录后展示的菜单） */
export const MENU_CODES = [`${MODULE}:menu:ticket`] as const;

/** 按钮码 —— 只控制显示，不控制接口 */
export const BTN_CODES = [
  `${MODULE}:button:ticketCreate`,
  `${MODULE}:button:ticketUpdate`,
  `${MODULE}:button:ticketDelete`,
] as const;

/** 接口码 —— 后端 @PreAuthorize 用的就是这几个，前端只在「权限自检」页展示 */
export const API_CODES = [
  `${MODULE}:api:ticketList`,
  `${MODULE}:api:ticketView`,
  `${MODULE}:api:ticketCreate`,
  `${MODULE}:api:ticketUpdate`,
  `${MODULE}:api:ticketDelete`,
] as const;

/** 数据权限码 —— 后端 @DataPerm 用它解析数据范围，前端只在「权限自检」页展示 */
export const DATA_CODES = [`${MODULE}:data:ticketList`] as const;

/** 方便按名字取用，避免在页面里硬编码字符串 */
export const PERMISSION = {
  menuTicket: MENU_CODES[0],
  buttonTicketCreate: BTN_CODES[0],
  buttonTicketUpdate: BTN_CODES[1],
  buttonTicketDelete: BTN_CODES[2],
  apiTicketList: API_CODES[0],
  apiTicketView: API_CODES[1],
  apiTicketCreate: API_CODES[2],
  apiTicketUpdate: API_CODES[3],
  apiTicketDelete: API_CODES[4],
  dataTicketList: DATA_CODES[0],
} as const;

/** 把所有关心的权限码展平成单一数组，登录后一次性 POST /api/${APP_NAME}/permissions/check */
export const ALL_PERMISSION_CODES: readonly string[] = [
  ...MENU_CODES,
  ...BTN_CODES,
  ...API_CODES,
  ...DATA_CODES,
];
