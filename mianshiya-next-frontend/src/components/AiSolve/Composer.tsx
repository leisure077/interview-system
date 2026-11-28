"use client";

import { useState } from "react";
import { Button, Input, Space } from "antd";
import { SendOutlined, StopOutlined } from "@ant-design/icons";

interface Props {
  sending: boolean;
  disabled?: boolean;
  onSend: (content: string) => void;
  onStop: () => void;
}

/**
 * 输入区：Enter 发送、Shift+Enter 换行；生成中把发送换成停止。
 */
const Composer = ({ sending, disabled, onSend, onStop }: Props) => {
  const [content, setContent] = useState("");

  const submit = () => {
    const text = content.trim();
    if (!text || sending) {
      return;
    }
    onSend(text);
    setContent("");
  };

  return (
    <Space.Compact style={{ width: "100%" }}>
      <Input.TextArea
        value={content}
        autoSize={{ minRows: 2, maxRows: 6 }}
        placeholder="描述你的思路或卡点，Enter 发送，Shift+Enter 换行"
        disabled={disabled}
        onChange={(e) => setContent(e.target.value)}
        onPressEnter={(e) => {
          if (!e.shiftKey) {
            e.preventDefault();
            submit();
          }
        }}
      />
      {sending ? (
        <Button danger icon={<StopOutlined />} onClick={onStop}>
          停止
        </Button>
      ) : (
        <Button type="primary" icon={<SendOutlined />} disabled={disabled} onClick={submit}>
          发送
        </Button>
      )}
    </Space.Compact>
  );
};

export default Composer;
