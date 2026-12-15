// @ts-ignore
/* eslint-disable */

/**
 * 新版「系统管理」模块的类型定义。
 *
 * 对应 changelog-0.2.sql 的表结构：
 *   dept / position / user / role / permission
 *   user_position / position_role / user_extra_role / role_perm
 */
declare namespace Sys {
  /** 部门 */
  type Dept = {
    id: number;
    /** 上级部门 id，0 表示顶级 */
    parentId: number;
    deptName: string;
    deptCode: string;
    /** 机构简称 */
    shortName?: string;
    /** 机构类型：company 公司 / subsidiary 子公司 / dept 部门 */
    deptType?: 'company' | 'subsidiary' | 'dept';
    phone?: string;
    fax?: string;
    address?: string;
    remark?: string;
    sort: number;
    createTime: string;
  };

  /** 部门树节点 */
  type DeptNode = Dept & { children: DeptNode[] };

  /** 职务（扁平字典：不挂部门、没有上下级） */
  type Position = {
    id: number;
    posName: string;
    posCode: string;
    /** 职务等级 —— 数字越小等级越高，列表与下拉按它升序 */
    posLevel: number;
    /** 职务等级名称 —— 同一等级共用（如 1 = 董事长级） */
    posLevelName?: string;
    description?: string;
    createTime: string;
  };

  /** 职务等级 —— 下拉选项（按等级分组，名称取同级最大值） */
  type PositionLevel = {
    posLevel: number;
    posLevelName?: string;
  };

  /** 岗位：部门 + 职务，用户挂的是岗位 */
  type Post = {
    id: number;
    /** 所属部门 */
    deptId: number;
    /** 所属部门名称（冗余字段，仅展示） */
    deptName?: string;
    /** 所属部门编码（冗余字段，导出用） */
    deptCode?: string;
    /** 关联职务 */
    positionId: number;
    /** 关联职务名称（冗余字段，仅展示） */
    posName?: string;
    /** 关联职务编码（冗余字段，仅展示） */
    posCode?: string;
    postName: string;
    postCode: string;
    /** 排序，越小越靠前 */
    sort: number;
    /** 1 启用 0 停用 */
    status: number;
    createTime: string;
    /** 在职人数（冗余字段，仅列表展示） */
    userCount?: number;
  };

  /** 用户 */
  type User = {
    id: number;
    username: string;
    /** 姓名 */
    displayName: string;
    email?: string;
    /** 人事主编制部门 id */
    deptId?: number | null;
    /** 行政直接上级（用户 id） */
    leaderId?: number | null;
    /** 1 启用 0 禁用 */
    status: number;
    createTime: string;
    /** 所属部门名称（冗余字段，仅展示） */
    deptName?: string;
    /** 直属上级姓名（冗余字段，仅展示） */
    leaderName?: string;
    /** 在职岗位 id 列表（冗余字段，仅展示） */
    postIds?: number[];
    /** 在职岗位名称（冗余字段，仅展示） */
    postNames?: string;
    /** 额外角色名称（冗余字段，仅展示） */
    extraRoleNames?: string;
  };

  /** 角色 */
  type Role = {
    id: number;
    roleName: string;
    roleCode: string;
    remark?: string;
    /** 已分配权限数（冗余字段，仅展示） */
    permCount?: number;
  };

  /** 权限 */
  type Permission = {
    id: number;
    /** 归属 client（sys_oauth_client.id）—— 权限按 client 隔离，(clientId, permCode) 唯一 */
    clientId: number;
    /** 父级权限 id，null 表示顶级菜单 */
    parentId?: number | null;
    /** 权限标识 */
    permCode: string;
    permName: string;
    /** menu / api / button */
    permType: 'menu' | 'api' | 'button' | 'data';
    /** 菜单图标（@ant-design/icons 导出名） */
    icon?: string;
    /** 组件路径 */
    component?: string;
    /** 路由路径（menu）或接口路径（api） */
    path?: string;
    /** 请求方法（仅 api 类型） */
    httpMethod?: string;
    /** 是否只能平台使用：1 是 0 否；只有平台（tenantId=1）能改 */
    isPlatformOnly?: number;
    /** 排序，越小越靠前 */
    sort: number;
  };

  /** 权限树节点。叶子节点不设 children，表格才会渲染成不可展开 */
  type PermissionNode = Permission & { children?: PermissionNode[] };

  /** 用户-岗位任职记录 */
  type UserPost = {
    id: number;
    userId: number;
    postId: number;
    /** 岗位名称（冗余字段，仅展示） */
    postName: string;
    /** 岗位编码（冗余字段，仅展示） */
    postCode: string;
    /** 岗位所属部门（冗余字段，仅展示） */
    deptId?: number;
    deptName?: string;
    /** 岗位关联的职务（冗余字段，仅展示） */
    positionId?: number;
    posName?: string;
    startAt: string;
    /** 离任时间，null 表示在职 */
    endAt: string | null;
    /** 1 在职 0 离任 */
    status: number;
    /** 1 默认岗位（管理员在「分配岗位」里设置，当前岗位失效时兜底） */
    isDefault?: number;
    /** 1 当前登录岗位（token 里的部门 / 公司 / 角色取它，切换岗位只改这个） */
    isCurrent?: number;
  };

  /** 岗位-角色绑定 */
  type PostRole = {
    id: number;
    postId: number;
    roleId: number;
    /** 数据权限范围：COMPANY / SUBSIDIARY / TOP_DEPT / DEPT / SELF */
    dataScope: string;
    /** 选填的部门 id，空数组表示不限部门 */
    dataScopeDeptIds: number[];
    roleName: string;
    roleCode: string;
    remark: string;
  };

  /** 用户-额外角色绑定 */
  type UserExtraRole = {
    id: number;
    userId: number;
    /** 授权岗位；历史数据为 null，表示不限岗位 */
    postId: number | null;
    /** 授权岗位名称（冗余字段，仅展示） */
    postName?: string;
    roleId: number;
    /** 覆盖同角色在 post_role 上的范围；null 表示不覆盖 */
    dataScope: string | null;
    /** 选填的部门 id，空数组表示不限部门 */
    dataScopeDeptIds: number[];
    /** 过期时间，null 表示永久 */
    expireAt: string | null;
    roleName: string;
    roleCode: string;
    remark: string;
  };

  /** 角色-权限绑定 */
  type RolePerm = {
    id: number;
    roleId: number;
    permId: number;
    permCode: string;
    permName: string;
    permType: 'menu' | 'api' | 'button' | 'data';
  };

  /** 商户（租户） */
  type Tenant = {
    id: number;
    /** 商户名称 */
    tenantName: string;
    /** 商户编码（全局唯一，业务标识） */
    tenantCode: string;
    /** 联系人 */
    contactName?: string;
    /** 联系电话 */
    contactPhone?: string;
    /** 商户邮箱 */
    email?: string;
    /** 商户 logo 地址 */
    logo?: string;
    /** 商户地址 */
    address?: string;
    /** 营业执照编号 */
    businessLicense?: string;
    /** 状态：1 正常 0 禁用 -1 注销 */
    status: number;
    /** 到期时间，null 表示长期有效 */
    expireTime?: string | null;
    remark?: string;
    createTime: string;
    updateTime?: string;
  };

  /** 字典类型 —— 一类下拉一条（例如 flow_category = 流程分类） */
  type DictType = {
    id: number;
    /** 字典编码，业务侧按它取选项；建好之后不可改 */
    dictCode: string;
    dictName: string;
    remark?: string;
    /** 1 启用 / 0 停用 */
    status: number;
    /** 字典项数量 */
    itemCount?: number;
    createTime?: string;
    updateTime?: string;
  };

  /** 字典项 —— 下拉里的每一条 */
  type DictItem = {
    id: number;
    dictCode: string;
    /** 展示文案 */
    itemLabel: string;
    /** 实际存值 */
    itemValue: string;
    sort: number;
    /** 1 启用 / 0 停用 */
    status: number;
    remark?: string;
    createTime?: string;
    updateTime?: string;
  };

  /** 字典选项 —— 业务下拉直接消费 */
  type DictOption = {
    label: string;
    value: string;
  };
}
