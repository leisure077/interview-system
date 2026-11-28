"use client";

import { Spin } from "antd";

/**
 * 全局路由加载态：dev 首次访问路由需要按需编译，没有反馈时看起来像「点了没反应」。
 */
export default function Loading() {
  return (
    <div
      style={{
        display: "flex",
        alignItems: "center",
        justifyContent: "center",
        minHeight: "40vh",
        paddingTop: 48,
      }}
    >
      <Spin size="large" />
    </div>
  );
}
