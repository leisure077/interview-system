import React from "react";
import "./index.css";

/**
 * 全局底部栏组件
 * @constructor
 */
export default function GlobalFooter() {
  const currentYear = new Date().getFullYear();

  return (
    <div className="global-footer">
      <span>© {currentYear} 面试刷题平台 · 为持续成长而设计</span>
    </div>
  );
}
