/**
 * @see https://umijs.org/docs/max/access#access
 *
 * 把后端权限码翻译成 useAccess() 可消费的布尔对象。
 *
 * 数据来源：登录后由 `app.tsx` 的 `getInitialState` 调用
 * `POST /api/${APP_NAME}/permissions/check`，把结果 `{code→boolean}` 缓存到
 * `initialState.permissionMap`，本工厂从这里同步读取。
 *
 * 权限码定义在 `src/access/permissionCodes.ts`。
 *
 * ⚠️ 这里的每个字段都只是「界面要不要显示」的判断依据。
 * 真正的拦截在后端接口上（@PreAuthorize），不要把这里的 false/true 当成安全保证。
 * */

import { PERMISSION } from './access/permissionCodes';
import { isPlatformTenant } from './utils/tenantContext';

type AccessState =
  | {
      currentUser?: User.CurrentUser;
      permissionMap?: Record<string, boolean>;
    }
  | undefined;

/**
 * 本应用对外暴露的 access 字段。
 *
 * `config/routes.ts` 里的 `access: 'canViewDemoTicket'` 就是查这里的 key，
 * 写成字符串是 umi 的约定，改名时两处要一起改。
 */
export type AccessKey =
  | 'canAdmin'
  | 'canView'
  | 'canViewDemoTicket'
  | 'canCreateDemoTicket'
  | 'canUpdateDemoTicket'
  | 'canDeleteDemoTicket';

export default function access(
  initialState: AccessState,
): Record<AccessKey, boolean> {
  const map = initialState?.permissionMap ?? {};
  const bool = (code: string): boolean => !!map[code];

  return {
    // 平台租户 + 已登录 = 管理页可见；普通商户走自己的菜单
    canAdmin: !!initialState?.currentUser && isPlatformTenant(),

    // 历史字段，模板里保留着，没有对应的权限码
    canView: true,

    // 菜单：决定侧边栏有没有「权限示例 · 工单」
    canViewDemoTicket: bool(PERMISSION.menuTicket),

    // 按钮：只控制显示。故意与接口码分开 ——
    // 去掉下面的按钮码后按钮消失，但如果接口码还在，手搓请求依然能成功；
    // 反过来只去掉接口码，按钮还在、点下去 403。这一对差异就是「按钮码不是安全边界」。
    canCreateDemoTicket: bool(PERMISSION.buttonTicketCreate),
    canUpdateDemoTicket: bool(PERMISSION.buttonTicketUpdate),
    canDeleteDemoTicket: bool(PERMISSION.buttonTicketDelete),
  };
}
