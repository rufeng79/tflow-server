// @ts-ignore
/* eslint-disable */

declare namespace User {
  /** 当前登录用户（GET /api/${APP_NAME}/currentUser 响应） */
  type CurrentUser = {
    id: number;
    username: string;
    /** 姓名（可在「个人设置」中修改） */
    displayName: string;
    email: string;
    /** 手机号：当前 mock 阶段返回 null，后端接入后填充 */
    phone?: string | null;
    /** 当前密码强度：弱 / 中 / 强 */
    passwordStrength?: string;
    /**
     * 所属租户 id：`1` = 平台，其他 = 租户。
     * 决定「平台专属」权限（isPlatformOnly）能不能改：只有平台能改。
     */
    tenantId?: string | number;
    /**
     * 当前登录岗位 id —— 从 JWT 的 `current_post_id` 解析，不是实时查库。
     * 和 `/currentUser/posts` 里的 `isCurrent` 岗位不一致时说明 token 还没换过来。
     */
    currentPostId?: number | string | null;
  };

  type FakeCaptcha = {
    code?: number;
    status?: string;
  };

  type LoginParams = {
    username?: string;
    password?: string;
    autoLogin?: boolean;
    type?: string;
  };

  /** 扫码登录 ticket 状态机（API.md §1.5） */
  type QrStatus = 'WAITING' | 'SCANNED' | 'CONFIRMED' | 'EXPIRED';

  /** 1.6 生成扫码登录 ticket 响应 */
  type QrTicketPayload = {
    /** ticket 标识（UUID），ticket TTL = 5 分钟 */
    ticket: string;
  };

  /** 1.7 轮询扫码登录状态响应 */
  type QrStatusResponse = {
    status: QrStatus;
    /** Mobile 用户 id；`SCANNED` / `CONFIRMED` 时返回 */
    userId?: number;
    /** 一次性兑换码，仅 `CONFIRMED` 时返回（TTL = 60 秒） */
    authCode?: string;
  };

  /** 1.11 Refresh Token 续签响应（同时通过 Set-Cookie 写入新 access_token / refresh_token） */
  type RefreshTokenResponse = {
    access_token: string;
    token_type: string;
    refresh_token: string;
  };

  type User = {
    id: number;
    username: string;
    email: string;
    phone?: string;
    status: number;
    /** 所属部门 id */
    deptId?: number;
    /** 所属部门名称（冗余字段，仅展示） */
    deptName?: string;
    /** 上级领导 userId */
    leaderUserId?: number;
    /** 上级领导用户名（冗余字段，仅展示） */
    leaderUserName?: string;
    createBy: number;
    createByName: string;
    updateBy: number;
    updateByName: string;
    createTime: string;
    updateTime: string;
  };
}