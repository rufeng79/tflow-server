import { LinkOutlined } from "@ant-design/icons";
import type { Settings as LayoutSettings } from "@ant-design/pro-components";
import { SettingDrawer } from "@ant-design/pro-components";
import type { RequestConfig, RunTimeLayoutConfig } from "@umijs/max";
import { history, Link } from "@umijs/max";
import { App } from "antd";
import dayjs from "dayjs";
import relativeTime from "dayjs/plugin/relativeTime";
import React from "react";

// Initialize dayjs plugins globally
dayjs.extend(relativeTime);

import timezone from "dayjs/plugin/timezone";
import utc from "dayjs/plugin/utc";
import { ALL_PERMISSION_CODES } from "@/access/permissionCodes";
import {
  AvatarDropdown,
  DocLink,
  ErrorBoundary,
  Footer,
  LangDropdown,
  OfflineBanner,
  VersionDropdown,
} from "@/components";
import { checkPermissions } from "@/services/permission/permissions";
import { listMenus } from "@/services/system/menus";
import { currentUser as queryCurrentUser } from "@/services/user/api";
import { buildMenuRoutes } from "@/utils/menu";
import { initCurrentTenantId } from "@/utils/tenantContext";
import defaultSettings from "../config/defaultSettings";
import { errorConfig } from "./requestErrorConfig";

dayjs.extend(utc);
dayjs.extend(timezone);

const isDev = process.env.NODE_ENV === "development";
const loginPath = "/user/login";

/**
 * @see https://umijs.org/docs/api/runtime-config#getinitialstate
 * */
export async function getInitialState(): Promise<{
  settings?: Partial<LayoutSettings>;
  currentUser?: User.CurrentUser;
  permissionMap?: Record<string, boolean>;
  /** 侧边栏菜单树，数据源是「菜单管理」 */
  menuTree?: Sys.PermissionNode[];
  loading?: boolean;
  fetchUserInfo?: () => Promise<User.CurrentUser | undefined>;
  settingDrawerOpen?: boolean;
}> {
  const fetchUserInfo = async () => {
    const result = await queryCurrentUser();
    // 平台用户上次选的商户：登录后先恢复，请求拦截器才能带上 X-Tenant-ID
    initCurrentTenantId(result.data);
    // token 里的 current_post_id 与库里的当前岗位不一致时（切了岗但没换 token），补一次续签
    return result?.data;
  };
  // 如果不是登录页面，执行
  const { location } = history;
  if (
    ![
      loginPath,
      "/user/register",
      "/user/register-result",
      "/exception/403",
      "/exception/404",
      "/exception/500",
    ].includes(location.pathname)
  ) {
    const currentUser = await fetchUserInfo();

    let permissionMap: Record<string, boolean> = {};
    if (currentUser) {
      try {
        const res = await checkPermissions([...ALL_PERMISSION_CODES]);
        permissionMap = res?.data ?? {};
      } catch {
        // 权限接口失败时不阻塞首屏；access() 会把所有权限视为 false
        permissionMap = {};
      }
    }
    // 侧边栏由「菜单管理」的数据渲染；接口失败时留空，
    // layout() 会回退到 config/routes.ts 渲染出来的菜单
    let menuTree: Sys.PermissionNode[] = [];
    try {
      const res = await listMenus();
      menuTree = res?.data ?? [];
    } catch {
      menuTree = [];
    }
    return {
      fetchUserInfo,
      currentUser,
      permissionMap,
      menuTree,
      settings: defaultSettings as Partial<LayoutSettings>,
      settingDrawerOpen: false,
    };
  }
  return {
    fetchUserInfo,
    settings: defaultSettings as Partial<LayoutSettings>,
    settingDrawerOpen: false,
  };
}

// ProLayout 支持的api https://procomponents.ant.design/components/layout
export const layout: RunTimeLayoutConfig = ({
  initialState,
  setInitialState,
}) => {
  // 侧边栏菜单来自「菜单管理」；拿不到数据时回退到 config/routes.ts 渲染的菜单
  const menuRoutes = buildMenuRoutes(initialState?.menuTree);
  return {
    menuItemRender: (item, dom) => {
      if (item.path) {
        return (
          <Link to={item.path} prefetch>
            {dom}
          </Link>
        );
      }
      return dom;
    },
    actionsRender: () => {
      // `locale: false` opts out of the language switcher. ProLayout's own
      // `locale` prop is a locale string, so narrow to the boolean toggle here.
      const localeEnabled =
        (initialState?.settings as { locale?: boolean })?.locale !== false;
      return [
        <DocLink key="doc" />,
        <VersionDropdown key="version" />,
        localeEnabled && <LangDropdown key="lang" />,
      ].filter(Boolean);
    },
    avatarProps: {
      title: initialState?.currentUser?.username,
      src: "https://gw.alipayobjects.com/zos/antfincdn/efFD%24IOql2/weixintupian_20170331104822.jpg",
      render: (_p, avatarChildren) => {
        return <AvatarDropdown>{avatarChildren}</AvatarDropdown>;
      },
    },
    // waterMarkProps: {
    //   content: initialState?.currentUser?.name,
    // },
    footerRender: () => <Footer />,
    onPageChange: () => {
      const { location } = history;

      // if (!initialState?.menuTree || initialState?.menuTree.length == 0) {
      //   history.push("/exception/403");
      //   return;
      // }

      // 如果没有登录，重定向到 login
      if (!initialState?.currentUser && location.pathname !== loginPath) {
        history.replace(
          `${loginPath}?redirect=${encodeURIComponent(
            location.pathname + location.search + location.hash
          )}`
        );
      }
    },
    bgLayoutImgList: [
      {
        src: "https://mdn.alipayobjects.com/yuyan_qk0oxh/afts/img/D2LWSqNny4sAAAAAAAAAAAAAFl94AQBr",
        left: 85,
        bottom: 100,
        height: "303px",
      },
      {
        src: "https://mdn.alipayobjects.com/yuyan_qk0oxh/afts/img/C2TWRpJpiC0AAAAAAAAAAAAAFl94AQBr",
        bottom: -68,
        right: -45,
        height: "303px",
      },
      {
        src: "https://mdn.alipayobjects.com/yuyan_qk0oxh/afts/img/F6vSTbj8KpYAAAAAAAAAAAAAFl94AQBr",
        bottom: 0,
        left: 0,
        width: "331px",
      },
    ],
    links: isDev
      ? [
          <Link key="openapi" to="/umi/plugin/openapi" target="_blank">
            <LinkOutlined />
            <span>OpenAPI 文档</span>
          </Link>,
        ]
      : [],
    // Replace ProLayout's default ErrorBoundary with our offline-aware version,
    // so chunk load errors show friendly messages instead of "Something went wrong."
    ErrorBoundary,
    menuHeaderRender: undefined,
    // 自定义 403 页面
    // unAccessible: <div>unAccessible</div>,
    // 增加一个 loading 的状态
    childrenRender: (children) => {
      // if (initialState?.loading) return <PageLoading />;
      return (
        <>
          {children}
          <SettingDrawer
            disableUrlParams
            enableDarkTheme
            collapse={initialState?.settingDrawerOpen}
            onCollapseChange={(open) => {
              setInitialState((s) => ({
                ...s,
                settingDrawerOpen: open,
              }));
            }}
            settings={initialState?.settings}
            onSettingChange={(settings) => {
              setInitialState((s) => ({
                ...s,
                settings,
              }));
            }}
          />
        </>
      );
    },
    ...initialState?.settings,
    // 放在 settings 之后：侧边栏以「菜单管理」的数据为准
    ...(menuRoutes.length > 0 ? { route: { children: menuRoutes } } : {}),
  };
};

/**
 * @name request 配置，可以配置错误处理
 * 它基于 axios 提供了一套统一的网络请求和错误处理方案。
 * @doc https://umijs.org/docs/max/request#配置
 */
export const request: RequestConfig = {
  ...errorConfig,
};

export function rootContainer(container: React.ReactNode) {
  return (
    <App>
      <OfflineBanner />
      <ErrorBoundary>{container}</ErrorBoundary>
    </App>
  );
}
