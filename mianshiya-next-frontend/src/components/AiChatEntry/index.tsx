"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { Button, message } from "antd";
import { RobotOutlined } from "@ant-design/icons";
import { createChatSession } from "@/libs/agentStream";

interface Props {
  size?: "large" | "middle" | "small";
}

/**
 * 主页 / 通用入口：创建一个 CHAT 类型会话并跳转到对话页。
 * 未登录时 createChatSession 会被后端 40100 拦截，agentStream 已统一跳登录。
 */
const AiChatEntry = ({ size = "large" }: Props) => {
  const router = useRouter();
  const [loading, setLoading] = useState(false);

  const start = async () => {
    setLoading(true);
    try {
      const result = await createChatSession("AI 对话");
      router.push(`/ai/solve/${result.id}`);
    } catch (e) {
      message.error((e as Error).message || "创建对话失败");
    } finally {
      setLoading(false);
    }
  };

  return (
    <Button type="primary" size={size} icon={<RobotOutlined />} loading={loading} onClick={start}>
      AI 对话
    </Button>
  );
};

export default AiChatEntry;
