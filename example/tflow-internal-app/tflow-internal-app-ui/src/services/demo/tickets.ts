import { APP_NAME } from '@/contants/contants';
import { request } from '@umijs/max';

/**
 * 权限示例 · 工单接口。
 *
 * 后端每个方法都挂了 `@PreAuthorize`，所以这些函数有两种失败方式：
 * - HTTP 403：没这个接口码（被 `requestErrorConfig` 统一处理成跳 403 页）
 * - HTTP 200 + `success: false`：业务错误（如「工单不存在或无权访问」）
 *
 * 「权限自检」页需要把这两种失败都拿到手里展示，所以给它开了
 * `skipErrorHandler` —— 见 `src/pages/demo/guard`。
 */

const BASE = `/api/${APP_NAME}/demo`;

/** 工单列表查询参数 */
export type TicketQuery = {
  keyword?: string;
  status?: number;
  page?: number;
  size?: number;
};

/** 分页响应（对应后端 PageResponse） */
export type TicketPage = {
  list: Demo.Ticket[];
  page: number;
  size: number;
  total: number;
};

/**
 * GET /api/{APP_NAME}/demo/tickets
 *
 * 需要 `{prefix}:api:ticketList`；返回的条数还会被数据权限收窄。
 */
export async function listTickets(
  params?: TicketQuery,
  options?: { [key: string]: any },
) {
  return request<{ success: boolean; data?: TicketPage; errorMessage?: string }>(
    `${BASE}/tickets`,
    {
      method: 'GET',
      params,
      ...(options || {}),
    },
  );
}

/**
 * GET /api/{APP_NAME}/demo/tickets/{id}
 *
 * 需要 `{prefix}:api:ticketView`；越权的 id 返回业务错误而不是 403。
 */
export async function getTicket(
  id: number,
  options?: { [key: string]: any },
) {
  return request<{ success: boolean; data?: Demo.Ticket; errorMessage?: string }>(
    `${BASE}/tickets/${id}`,
    {
      method: 'GET',
      ...(options || {}),
    },
  );
}

/**
 * POST /api/{APP_NAME}/demo/tickets
 *
 * 需要 `{prefix}:api:ticketCreate`。
 */
export async function addTicket(
  body: Demo.TicketSaveParams,
  options?: { [key: string]: any },
) {
  return request<{ success: boolean; data?: number }>(`${BASE}/tickets`, {
    method: 'POST',
    data: body,
    ...(options || {}),
  });
}

/**
 * PUT /api/{APP_NAME}/demo/tickets/{id}
 *
 * 需要 `{prefix}:api:ticketUpdate`。
 */
export async function updateTicket(
  id: number,
  body: Demo.TicketSaveParams,
  options?: { [key: string]: any },
) {
  return request<{ success: boolean }>(`${BASE}/tickets/${id}`, {
    method: 'PUT',
    data: body,
    ...(options || {}),
  });
}

/**
 * DELETE /api/{APP_NAME}/demo/tickets/{id}
 *
 * 需要 `{prefix}:api:ticketDelete`。
 */
export async function removeTicket(
  id: number,
  options?: { [key: string]: any },
) {
  return request<{ success: boolean }>(`${BASE}/tickets/${id}`, {
    method: 'DELETE',
    ...(options || {}),
  });
}

/**
 * GET /api/{APP_NAME}/demo/permission-profile
 *
 * 「我是谁 + 我在工单上的数据范围」—— 不需要任何权限码，登录即可。
 */
export async function getPermissionProfile(options?: { [key: string]: any }) {
  return request<{ success: boolean; data?: Demo.PermissionProfile }>(
    `${BASE}/permission-profile`,
    {
      method: 'GET',
      ...(options || {}),
    },
  );
}
