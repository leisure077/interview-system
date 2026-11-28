"use client";

import { Radio, Space, Typography } from "antd";

interface Props {
  value: number;
  onChange: (level: number) => void;
  disabled?: boolean;
}

const OPTIONS = [
  { label: "L0 只提示", value: 0 },
  { label: "L1 给思路", value: 1 },
  { label: "L2 关键步骤", value: 2 },
  { label: "L3 看讲解", value: 3 },
];

/**
 * 提示级别：控制 AI 的「泄漏程度」，默认 L0 只给方向，避免一上来就看答案。
 */
const HintLevelSelect = ({ value, onChange, disabled }: Props) => {
  return (
    <Space direction="vertical" size={4}>
      <Typography.Text type="secondary">提示级别</Typography.Text>
      <Radio.Group
        optionType="button"
        buttonStyle="solid"
        size="small"
        value={value}
        disabled={disabled}
        options={OPTIONS}
        onChange={(e) => onChange(Number(e.target.value))}
      />
    </Space>
  );
};

export default HintLevelSelect;
