"use client";
import { CodeOutlined, GithubOutlined, LogoutOutlined, UserOutlined } from "@ant-design/icons";
import { ProLayout } from "@ant-design/pro-components";
import { Dropdown, message } from "antd";
import ConfigProvider from "antd/es/config-provider";
import React from "react";
import { usePathname, useRouter } from "next/navigation";
import Link from "next/link";
import GlobalFooter from "@/components/GlobalFooter";
import { menus } from "../../../config/menu";
import { useDispatch, useSelector } from "react-redux";
import { AppDispatch, RootState } from "@/stores";
import getAccessibleMenus from "@/access/menuAccess";
import { userLogoutUsingPost } from "@/api/userController";
import { setLoginUser } from "@/stores/loginUser";
import { DEFAULT_USER } from "@/constants/user";
import SearchInput from "@/layouts/BasicLayout/components/SearchInput";
import AiAssistant from "@/components/AiAssistant";
import { getErrorMessage } from "@/utils/error";
import "./index.css";

interface Props {
  children: React.ReactNode;
}

/**
 * 全局通用布局
 * @param children
 * @constructor
 */
export default function BasicLayout({ children }: Props) {
  const pathname = usePathname();
  // 当前登录用户
  const loginUser = useSelector((state: RootState) => state.loginUser);
  const dispatch = useDispatch<AppDispatch>();
  const router = useRouter();

  // 新宿主接管判断：任何 scene 开启 flag 时，隐藏旧 AiAssistant（避免双渲染 + 全局清除历史按钮）
  const featureFlags = useSelector((state: RootState) => state.aiHost.featureFlags);
  const anyHostActive = Object.values(featureFlags).some(Boolean);

  /**
   * 用户注销：前端先清状态 + 立即跳转，后端登出异步在后台跑。
   * 不再 await 后端 logout（只需清 Redis token，~7ms），
   * 避免阻塞 router.push 导致感知延迟。
   */
  const userLogout = async () => {
    try {
      // 1. 先清前端 Redux 登录态（UI 立即变"访客"）
      dispatch(setLoginUser(DEFAULT_USER));
      // 2. 立即跳登录页（客户端路由跳转 ~200ms）
      router.push("/user/login");
      // 3. 后台异步告诉后端登出（清 Sa-Token session），不阻塞 UI
      void userLogoutUsingPost().catch(() => {
        /* 后端可能因 session 已被后续页面清掉，忽略 */
      });
      // 4. toast 放在跳转前弹，让用户有明确反馈
      message.success("已退出登录", 1);
    } catch (e) {
      message.error("操作失败，" + getErrorMessage(e));
    }
  };

  return (
    <ConfigProvider
      theme={{
        token: {
          colorPrimary: "#2f6fe4",
          colorInfo: "#2f6fe4",
          colorLink: "#2b5fc7",
          colorText: "#17254d",
          colorTextSecondary: "#62739a",
          colorBorder: "#dfe7f6",
          colorBgLayout: "#f5f8ff",
          colorBgContainer: "#ffffff",
          borderRadius: 10,
          borderRadiusLG: 14,
          fontFamily:
            '-apple-system, BlinkMacSystemFont, "Segoe UI", "PingFang SC", "Microsoft YaHei", sans-serif',
        },
      }}
    >
      <div id="basicLayout">
        <ProLayout
        title="面试刷题平台"
        layout="top"
        logo={
          <span className="brand-mark" aria-label="面试刷题平台">
            <img src="/assets/logo-otter-cap-64.png" alt="墨师 · 面试刷题平台" style={{ width: 32, height: 32 }} />
          </span>
        }
        location={{
          pathname,
        }}
        avatarProps={{
          src: loginUser.userAvatar || "/assets/notLoginUser.png",
          size: "small",
          title: loginUser.userName || "访客",
          render: (props, dom) => {
            if (!loginUser.id) {
              return (
                <div
                  onClick={() => {
                    router.push("/user/login");
                  }}
                >
                  {dom}
                </div>
              );
            }
            return (
              <Dropdown
                menu={{
                  items: [
                    {
                      key: "userCenter",
                      icon: <UserOutlined />,
                      label: "个人中心",
                    },
                    {
                      key: "logout",
                      icon: <LogoutOutlined />,
                      label: "退出登录",
                    },
                  ],
                  onClick: async (event: { key: React.Key }) => {
                    const { key } = event;
                    if (key === "logout") {
                      userLogout();
                    } else if (key === "userCenter") {
                      router.push("/user/center");
                    }
                  },
                }}
              >
                {dom}
              </Dropdown>
            );
          },
        }}
        actionsRender={(props) => {
          if (props.isMobile) return [];
          return [
            <SearchInput key="search" />,
            <a
              key="github"
              href="https://github.com/leisure077/interview-system"
              target="_blank"
            >
              <GithubOutlined key="GithubOutlined" />
            </a>,
          ];
        }}
        headerTitleRender={(logo, title, _) => {
          return (
            <Link href="/" className="brand-link">
              {logo}
              {title}
            </Link>
          );
        }}
        // 渲染底部栏
        footerRender={() => {
          return <GlobalFooter />;
        }}
        onMenuHeaderClick={(e) => console.log(e)}
        // 定义有哪些菜单
        menuDataRender={() => {
          return getAccessibleMenus(loginUser, menus);
        }}
        // 定义了菜单项如何渲染
        menuItemRender={(item, dom) => (
          <Link href={item.path || "/"} target={item.target}>
            {dom}
          </Link>
        )}
        >
          {children}
        </ProLayout>
        {/* 墨师：旧版 AiAssistant（被新悬浮球宿主接管时隐藏，避免双渲染）
            当所有 scene 的 feature flag 都关闭时才回退显示旧版 */}
        {!anyHostActive && <AiAssistant />}
      </div>
    </ConfigProvider>
  );
}
