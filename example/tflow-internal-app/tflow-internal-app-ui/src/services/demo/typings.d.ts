// @ts-ignore
/* eslint-disable */

/**
 * 权限示例（工单）相关的类型。
 *
 * 对应后端 `com.tflow.example.internalapp.server.demo` 下的 DTO。
 */
declare namespace Demo {
  /** 工单 */
  type Ticket = {
    id: number;
    title: string;
    content?: string | null;
    /** 1 待处理 / 2 处理中 / 3 已完成 */
    status: number;
    /** 归属部门 —— 数据权限按它过滤 */
    deptId?: number | null;
    /** 创建人 —— 数据权限「仅本人」按它过滤 */
    createBy?: number | null;
    createTime?: string;
    updateTime?: string;
  };

  /** 新建 / 修改工单入参 */
  type TicketSaveParams = {
    title: string;
    content?: string;
    status?: number;
    deptId?: number | null;
  };

  /** 数据范围 */
  type DataScope = {
    /** SELF / DEPT / TOP_DEPT / SUBSIDIARY / COMPANY */
    level: string;
    /** 部门范围（SELF 时为空数组） */
    deptIds: number[];
    /** 用户范围（仅 SELF 时有值） */
    userId?: number | null;
  };

  /** 权限自检：我是谁 + 我的数据范围 */
  type PermissionProfile = {
    userId?: number;
    username?: string;
    tenantId?: number;
    companyId?: number | null;
    subsidiaryId?: number | null;
    topDeptId?: number | null;
    deptId?: number | null;
    currentPostId?: number | null;
    /** 格式：角色id:范围:部门id,部门id */
    postRoleCodes?: string[];
    userRoleCodes?: string[];
    /** null 表示「数据权限没配 → 不过滤」 */
    dataScope?: DataScope | null;
  };
}
