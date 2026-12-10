// @ts-ignore
/* eslint-disable */

declare namespace Permission {
  type PermissionStatus = 0 | 1;
  /** 权限类型：菜单/按钮/接口/数据范围 */
  type ResourceType = 'menu' | 'button' | 'api' | 'data';

  type PermissionItem = {
    id: number;
    permissionName: string;
    permissionCode: string;
    resourceType: ResourceType;
    /** 所属客户端 id */
    clientId: number;
    /** 所属业务功能 id */
    bizFunctionId: number;
    /** 父级权限 id（0 表示顶级） */
    parentId: number;
    /** 接口路径或路由路径 */
    path: string;
    /** 排序值，越小越靠前 */
    sort: number;
    description: string;
    status: PermissionStatus;
    createBy: number;
    createByName: string;
    updateBy: number;
    updateByName: string;
    createTime: string;
    updateTime: string;
  };
}
