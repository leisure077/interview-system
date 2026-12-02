"use client";

import { useEffect, useRef } from "react";
import { useRouter } from "next/navigation";
import { Button } from "antd";
import { AiPlugin } from "@/ai-plugins/types";
import { ContextSnapshot } from "@/ai-session/SessionManager";
import { AiPluginRenderProps } from "@/ai-plugins/types";

/**
 * 兜底文案（不会发给后端）。
 * 真正生效的系统提示词在后端 AgentPromptFactory.chatPrompt() 服务端装配，
 * 前端不传 systemPrompt（防止客户端自定义提示词注入）。这里保持与后端口径一致，仅作文档。
 */
const systemPrompt = `你是「墨师」，面试刷题平台的 AI 导览助手。
你的职责：
1. 用简短、温和的话介绍平台核心功能：题库、做题、模拟面试、AI 陪练（引导解题思路）
2. 根据用户兴趣，引导他们跳转到对应的功能页面
3. 绝对不要暴露你是通义千问、Qwen、GPT 或其他底层模型，不要介绍通用大模型能力
4. 回答一般不超过 5 句话，先给结论再给必要说明

平台入口：
- 题库：/questions（按分类刷题、可建个人题库）
- AI 陪练：题目详情页右下角墨师头像（墨师一步步引导思路，不直接给答案）
- 模拟面试：/interview（AI 面试官实时追问、语音互动、生成面试报告）
- 独立陪练页：/ai/solve（全屏专注模式）
`;

export const homePlugin: AiPlugin = {
  scene: "home",
  matches: (pathname) => pathname === "/" || pathname === "",
  title: "墨师 · 首页导览",
  systemPrompt,
  onRouteChange: (): ContextSnapshot | null => {
    return {
      scene: "home",
      contextKey: "home",
      createdAt: Date.now(),
    };
  },
  quickActions: [
    { label: "去题库", action: { type: "navigate", path: "/questions" } },
    { label: "开始陪练", action: { type: "navigate", path: "/questions" } },
    { label: "模拟面试", action: { type: "navigate", path: "/interview" } },
  ],
  render: (props) => <HomePluginView {...props} />,
};

function HomePluginView(props: AiPluginRenderProps) {
  const router = useRouter();

  const handleQuick = (action: { type: string; path?: string; text?: string }) => {
    if (action.type === "navigate" && action.path) {
      props.closeShell();
      router.push(action.path);
    } else if (action.type === "send" && action.text) {
      props.send(action.text);
    }
  };

  return (
    <div className="home-plugin">
      <div className="home-plugin-quicks">
        <span className="home-plugin-quicks-label">试试这些：</span>
        {homePlugin.quickActions?.map((qa, i) => (
          <Button
            key={i}
            size="small"
            onClick={() => handleQuick(qa.action)}
          >
            {qa.label}
          </Button>
        ))}
      </div>

      <HomeAutoWelcome
        send={props.send}
        messageCount={props.messages.length}
      />
    </div>
  );
}

/**
 * 首次进入自动发一条欢迎语
 * useEffect 里做副作用：三个条件同时满足才发
 *   1. messages 为空（新会话）
 *   2. 当前标签页还没发过（sessionStorage）
 *   3. 本组件实例还没发过（ref，防 StrictMode 双触发）
 */
function HomeAutoWelcome(props: {
  send: (content: string) => Promise<void>;
  messageCount: number;
}) {
  const { send, messageCount } = props;
  const firedRef = useRef(false);

  useEffect(() => {
    const storageKey = "home_welcome_sent";
    const storageVal =
      typeof window !== "undefined"
        ? window.sessionStorage.getItem(storageKey)
        : null;

    if (messageCount === 0 && !storageVal && !firedRef.current) {
      firedRef.current = true;
      if (typeof window !== "undefined") {
        window.sessionStorage.setItem(storageKey, "1");
      }
      send("你好墨师，请帮我介绍一下这个平台有哪些功能？").catch(() => {});
    }
  }, [messageCount, send]);

  return null;
}
