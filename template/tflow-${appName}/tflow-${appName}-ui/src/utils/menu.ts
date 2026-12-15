import type { MenuDataItem } from '@ant-design/pro-components';
import { renderMenuIcon } from './menuIcons';
import { isPlatformTenant } from './tenantContext';

/**
 * 平台专属菜单的路径。
 *
 * 这类菜单只在「当前商户 = 平台管理」时出现：平台用户切到某个商户之后
 * 看的是那个商户的视角，不该再看到商户管理。菜单节点上带了
 * `isPlatformOnly = 1` 的同样按平台专属处理，这里列出来是为了兼容
 * 历史数据里没有打这个标记的菜单。
 */
const PLATFORM_ONLY_MENU_PATHS = new Set(['/tenants']);

/** 该路由是不是平台专属页面（非平台商户视角下不可访问） */
export const isPlatformOnlyMenuPath = (path?: string): boolean =>
  !!path && PLATFORM_ONLY_MENU_PATHS.has(path);

/** 节点是否只在平台管理视角下可见 */
const isPlatformOnlyNode = (node: Sys.PermissionNode): boolean =>
  node.isPlatformOnly === 1 || isPlatformOnlyMenuPath(node.path);

/**
 * 把「菜单管理」里的菜单树转成 ProLayout 的 route 结构。
 *
 * - `name` 用权限名称，`locale: false` 关掉菜单国际化，
 *   否则 ProLayout 会拿 `menu.xxx` 去查语言包，查不到才回退到 name。
 * - `icon` 存的是 @ant-design/icons 的导出名，这里解析成组件。
 * - 只有菜单类型（permType === 'menu'）且有路径的节点才会进菜单。
 * - 平台专属菜单在非平台商户视角下整棵跳过。
 */
export const buildMenuRoutes = (
  nodes: Sys.PermissionNode[] | undefined,
): MenuDataItem[] => {
  const hidePlatformOnly = !isPlatformTenant();
  return (nodes ?? [])
    .filter((node) => node.permType === 'menu' && !!node.path)
    .filter((node) => !(hidePlatformOnly && isPlatformOnlyNode(node)))
    .map((node) => {
      const children = buildMenuRoutes(node.children);
      return {
        path: node.path,
        name: node.permName,
        locale: false as const,
        icon: renderMenuIcon(node.icon) ?? undefined,
        ...(children.length > 0 ? { children } : {}),
      };
    });
};
