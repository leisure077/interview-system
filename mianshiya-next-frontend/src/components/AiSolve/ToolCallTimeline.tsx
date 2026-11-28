"use client";

import { Collapse, Empty, Space, Tag, Typography } from "antd";
import { AgentStepItem } from "@/libs/agentStream";

interface Props {
  steps: AgentStepItem[];
}

const KIND_LABEL: Record<string, string> = {
  MODEL: "模型",
  TOOL_CALL: "调用工具",
  TOOL_RESULT: "工具结果",
};

const KIND_COLOR: Record<string, string> = {
  MODEL: "blue",
  TOOL_CALL: "orange",
  TOOL_RESULT: "green",
};

/**
 * 工具时间线：把模型请求了哪个工具、拿到什么结果可视化成可折叠面板。
 * 默认折叠，避免抢占对话正文的注意力。
 */
const ToolCallTimeline = ({ steps }: Props) => {
  if (!steps || steps.length === 0) {
    return <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="暂无工具调用" />;
  }
  const items = steps.map((step, index) => ({
    key: `${step.seq ?? index}`,
    label: (
      <Space size={6}>
        <Tag color={KIND_COLOR[step.kind] ?? "default"}>{KIND_LABEL[step.kind] ?? step.kind}</Tag>
        {step.toolName && <Typography.Text strong>{step.toolName}</Typography.Text>}
        {typeof step.costMs === "number" && step.costMs > 0 && (
          <Typography.Text type="secondary">{step.costMs}ms</Typography.Text>
        )}
      </Space>
    ),
    children: (
      <Typography.Paragraph
        style={{ marginBottom: 0, whiteSpace: "pre-wrap", maxHeight: 260, overflow: "auto" }}
      >
        {step.content || "（空）"}
      </Typography.Paragraph>
    ),
  }));
  return <Collapse size="small" items={items} />;
};

export default ToolCallTimeline;
