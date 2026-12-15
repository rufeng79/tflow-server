// @ts-ignore
/* eslint-disable */
import { APP_NAME } from '@/contants/contants';
import { request } from '@umijs/max';

/**
 * POST /api/${APP_NAME}/permissions/check — 批量校验当前登录用户持有的权限码。
 *
 * 调用方把页面上关心的 menu/button 码列出来一次性 POST，
 * 后端按当前用户角色返回 `code → boolean` 的 map。
 *
 * 返回的 map 一定包含请求里的所有 key，未知码默认 false。
 */
export async function checkPermissions(
  codes: string[],
  options?: { [key: string]: any },
) {
  return request<{
    success: boolean;
    data?: Record<string, boolean>;
  }>(`/api/${APP_NAME}/permissions/check`, {
    method: 'POST',
    data: { codes },
    ...(options || {}),
  });
}
