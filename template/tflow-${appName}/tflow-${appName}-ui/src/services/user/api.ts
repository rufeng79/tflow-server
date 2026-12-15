// @ts-ignore
/* eslint-disable */
import { APP_NAME } from '@/contants/contants';
import { request } from '@umijs/max';

/** 获取当前的用户 GET /api/${APP_NAME}/currentUser */
export async function currentUser(options?: { [key: string]: any }) {
  return request<{ data: User.CurrentUser }>(`/api/${APP_NAME}/currentUser`, {
    method: 'GET',
    ...(options || {}),
  });
}

/** 退出登录接口 POST /api/login/outLogin */
export async function outLogin(options?: { [key: string]: any }) {
  return request<Record<string, any>>(`/api/${APP_NAME}/logout`, {
    method: 'POST',
    ...(options || {}),
  });
}

/** 1.11 Refresh Token 续签 PUT /api/${APP_NAME}/refreshToken
 *
 * 浏览器会通过 cookie（path=/api/${APP_NAME}/refreshToken 的 refresh_token）自动带上；
 * 也可通过 `options.headers['X-RefreshToken']` 显式传入（移动端常用）。
 * 服务端响应同时 Set-Cookie 写入新的 access_token / refresh_token。
 */
export async function refreshToken(options?: { [key: string]: any }) {
  return request<{ data: User.RefreshTokenResponse }>(`/api/${APP_NAME}/refreshToken`, {
    method: 'PUT',
    ...(options || {}),
    skipErrorHandler: true
  });
}