"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { Button, message } from "antd";
import { RobotOutlined } from "@ant-design/icons";
import { createSolveSession } from "@/libs/agentStream";

interface Props {
  questionId: number;
}

/**
 * 题目详情页的「AI 陪练」入口：创建 SOLVE 会话后跳转到陪练页。
 * 已登录校验由后端统一处理（未登录时前端请求会跳登录页）。
 */
const AiSolveEntry = ({ questionId }: Props) => {
  const router = useRouter();
  const [loading, setLoading] = useState(false);

  const start = async () => {
    setLoading(true);
    try {
      const result = await createSolveSession(questionId, 0);
      router.push(`/ai/solve/${result.id}`);
    } catch (e) {
      message.error((e as Error).message || "创建陪练会话失败");
    } finally {
      setLoading(false);
    }
  };

  return (
    <Button type="primary" icon={<RobotOutlined />} loading={loading} onClick={start}>
      AI 陪练
    </Button>
  );
};

export default AiSolveEntry;
