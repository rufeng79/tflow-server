import { APP_NAME } from '@/contants/contants';
import { request } from '@umijs/max';

/**
 * GET /api/${APP_NAME}/menus — 当前用户的菜单树
 *
 * 侧边栏由「菜单管理」的数据渲染，这个接口是菜单的数据源。
 * 真实后端在这里按登录用户的权限过滤，只返回他有权看到的菜单。
 */
export async function listMenus(options?: { [key: string]: any }) {
  return request<{ success: boolean; data?: Sys.PermissionNode[] }>(
    `/api/${APP_NAME}/menus`,
    {
      method: 'GET',
      ...(options || {}),
    },
  );
}
