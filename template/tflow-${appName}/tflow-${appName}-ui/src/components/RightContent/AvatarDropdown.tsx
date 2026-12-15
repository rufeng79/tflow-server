import {
  LogoutOutlined,
  SettingOutlined,
  SkinOutlined,
} from "@ant-design/icons";
import { history, useModel } from "@umijs/max";
import type { MenuProps } from "antd";
import { Spin } from "antd";
import React, { startTransition } from "react";
import { outLogin, currentUser as queryCurrentUser } from "@/services/user/api";
import HeaderDropdown from "../HeaderDropdown";

type GlobalHeaderRightProps = {
  children?: React.ReactNode;
};

const menuItems: MenuProps["items"] = [
  {
    key: "settings",
    icon: <SettingOutlined />,
    label: "个人设置",
  },
  {
    key: "theme",
    icon: <SkinOutlined />,
    label: "主题设置",
  },
  {
    type: "divider" as const,
  },
  {
    key: "logout",
    icon: <LogoutOutlined />,
    label: "退出登录",
  },
];

const loginOut = async () => {
  try {
    await outLogin();
  } catch {
    // Local logout has already cleared user state; proceed to re-check.
  }
  // 再调一次 currentUser：服务端已清登录态，会返回 401，
  // 全局错误处理（requestErrorConfig.ts）会自动跳 /api/login → /user/login。
  try {
    await queryCurrentUser();
  } catch {
    // 401 由 requestErrorConfig 处理；其他错误吞掉即可。
  }
};

export const AvatarDropdown: React.FC<GlobalHeaderRightProps> = ({
  children,
}) => {
  const { initialState, setInitialState } = useModel("@@initialState");

  const onMenuClick: MenuProps["onClick"] = (event) => {
    const { key } = event;
    if (key === "logout") {
      startTransition(() => {
        setInitialState((s) => ({ ...s, currentUser: undefined }));
      });
      loginOut();
      return;
    }
    if (key === "theme") {
      setInitialState((s) => ({ ...s, settingDrawerOpen: true }));
      return;
    }
    history.push(`/account/${key}`);
  };

  if (!initialState) {
    return <Spin size="small" />;
  }

  const { currentUser } = initialState;

  if (!currentUser) {
    return <Spin size="small" />;
  }

  return (
    <HeaderDropdown
      placement="bottomRight"
      menu={{
        selectedKeys: [],
        onClick: onMenuClick,
        items: menuItems,
      }}
      arrow
    >
      {children}
    </HeaderDropdown>
  );
};
