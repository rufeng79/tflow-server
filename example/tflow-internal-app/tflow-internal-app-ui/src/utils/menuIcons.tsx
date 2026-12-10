import {
  AlertOutlined,
  ApartmentOutlined,
  ApiOutlined,
  AppstoreOutlined,
  BranchesOutlined,
  CloudServerOutlined,
  ControlOutlined,
  CrownOutlined,
  DashboardOutlined,
  DatabaseOutlined,
  FileTextOutlined,
  FlagOutlined,
  FolderOutlined,
  FormOutlined,
  GiftOutlined,
  KeyOutlined,
  MenuOutlined,
  ProfileOutlined,
  ProjectOutlined,
  RocketOutlined,
  SafetyOutlined,
  SearchOutlined,
  SettingOutlined,
  ShopOutlined,
  SmileOutlined,
  SolutionOutlined,
  TableOutlined,
  TeamOutlined,
  UserOutlined,
} from '@ant-design/icons';
import React from 'react';

type MenuIconComponent = typeof UserOutlined;

/**
 * 可选菜单图标：名称（即 @ant-design/icons 的导出名）→ 组件。
 * 显式具名引入，便于 tree-shake。
 */
const MENU_ICONS: Record<string, MenuIconComponent> = {
  AlertOutlined,
  ApiOutlined,
  ApartmentOutlined,
  AppstoreOutlined,
  BranchesOutlined,
  CloudServerOutlined,
  ControlOutlined,
  CrownOutlined,
  DashboardOutlined,
  DatabaseOutlined,
  FileTextOutlined,
  FlagOutlined,
  FolderOutlined,
  FormOutlined,
  GiftOutlined,
  KeyOutlined,
  MenuOutlined,
  ProfileOutlined,
  ProjectOutlined,
  RocketOutlined,
  SafetyOutlined,
  SearchOutlined,
  SettingOutlined,
  ShopOutlined,
  SmileOutlined,
  SolutionOutlined,
  TableOutlined,
  TeamOutlined,
  UserOutlined,
};

/** 全部可选图标名 */
export const MENU_ICON_NAMES = Object.keys(MENU_ICONS);

/** 按名称渲染菜单图标，名称不存在时返回 null */
export const renderMenuIcon = (name?: string | null) => {
  if (!name) return null;
  const Icon = MENU_ICONS[name];
  return Icon ? <Icon /> : null;
};
