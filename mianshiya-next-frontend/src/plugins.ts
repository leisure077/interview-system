"use client";

/**
 * 插件注册入口 —— 被 AiHostLayout import 一次，全局只调用一次 register
 * Step 6 迁移完所有场景后，这里注册所有 4 个插件（home/questions/question/interview）
 */
import { pluginRegistry } from "@/ai-plugins/registry";
import { homePlugin } from "@/ai-plugins/home";
import { questionsPlugin } from "@/ai-plugins/questions";
import { questionPlugin } from "@/ai-plugins/question";

export function registerAllPlugins() {
  // 已实现
  pluginRegistry.register(homePlugin);
  pluginRegistry.register(questionsPlugin);
  pluginRegistry.register(questionPlugin);

  // 占位（Step 5 实现后取消注释）
  // pluginRegistry.register(interviewPlugin);

  return pluginRegistry;
}

// 模块加载时立即注册（只执行一次）
registerAllPlugins();
