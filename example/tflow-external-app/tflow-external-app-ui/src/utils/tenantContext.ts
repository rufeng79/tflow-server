/**
 * 当前操作的商户（租户）上下文。
 *
 * 平台用户（`tenantId = 1`）可以在顶栏切换「当前操作的商户」，切换后的 id 会：
 * - 存进模块级变量，供 `src/requestErrorConfig.ts` 的请求拦截器同步读取，
 *   拼成 `X-Tenant-ID` 请求头发给后端；
 * - 写进 localStorage（按用户 id 分键），刷新页面后仍然生效。
 *
 * 下拉是必选的：平台用户默认选中自己的租户（平台管理），不会存在「没选」的状态，
 * 所以平台用户的每个请求都会带上 `X-Tenant-ID`。
 *
 * 非平台用户没有切换入口，`initCurrentTenantId` 会把残留的商户 id 清掉，
 * 避免换个账号登录还带着上一个账号的商户上下文。
 */

/** 平台租户 id：只有平台用户能切换商户 */
export const PLATFORM_TENANT_ID = 1;

const STORAGE_KEY_PREFIX = 'currentTenantId:';

/** 当前商户 id（模块级，供请求拦截器同步读取） */
let currentTenantId: string | undefined;

const storageKey = (userId: number | string) =>
  `${STORAGE_KEY_PREFIX}${userId}`;

/**
 * 登录后初始化商户上下文。
 *
 * 平台用户沿用上次选的商户，没选过则默认自己的租户；其他用户一律清空 ——
 * 他们没有切换商户的权限，商户由登录态决定。
 */
export const initCurrentTenantId = (user?: {
  id?: number | string;
  tenantId?: number | string;
}) => {
  const isPlatform = Number(user?.tenantId) === PLATFORM_TENANT_ID;
  if (!isPlatform) {
    currentTenantId = undefined;
    return;
  }
  const stored =
    user?.id === undefined
      ? undefined
      : localStorage.getItem(storageKey(user.id));
  currentTenantId = stored ?? String(user?.tenantId ?? PLATFORM_TENANT_ID);
};

/** 切换商户。下拉是必选的，不接受空值 */
export const setCurrentTenantId = (
  tenantId: string | number,
  userId?: number | string,
) => {
  currentTenantId = String(tenantId);
  if (userId !== undefined) {
    localStorage.setItem(storageKey(userId), currentTenantId);
  }
};

/** 当前商户 id，供请求拦截器读取 */
export const getCurrentTenantId = (): string | undefined => currentTenantId;

/**
 * 当前操作的商户是不是「平台管理」自己（id = 1）。
 *
 * 平台专属能力（如商户管理）只在操作平台自己的数据时可见 ——
 * 平台用户切到某个商户后，看到的就是那个商户的视角。
 */
export const isPlatformTenant = (): boolean =>
  getCurrentTenantId() === String(PLATFORM_TENANT_ID);
