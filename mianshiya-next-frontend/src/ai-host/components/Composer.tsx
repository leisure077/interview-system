"use client";

import { useEffect, useState } from "react";
import { Button, Input, Space } from "antd";
import { SendOutlined, StopOutlined } from "@ant-design/icons";

export interface ComposerProps {
  sending: boolean;
  disabled?: boolean;
  onSend: (content: string) => void;
  onStop: () => void;
  placeholder?: string;
}

/**
 * 统一输入区
 * Enter 发送 / Shift+Enter 换行；sending 时禁用输入 + 按钮变停止
 *
 * 清空时机（修正竞态 Bug）：
 *   submit() 只调 onSend，不立即清空。
 *   useEffect 监听 sending：sending === true 时再清空。
 *   理由：按下回车后瞬间继续打字 → 新字会被 submit 里的立即清空吃掉。
 *   sending 变 true 说明宿主已接受这次发送，此时清空最安全。
 */
export default function Composer(props: ComposerProps) {
  const {
    sending,
    disabled,
    onSend,
    onStop,
    placeholder = "描述你的思路或卡点，Enter 发送，Shift+Enter 换行",
  } = props;

  const [content, setContent] = useState("");

  // sending 变 true 时清空（不立即清空防竞态）
  useEffect(() => {
    if (sending) {
      setContent("");
    }
  }, [sending]);

  const submit = () => {
    const text = content.trim();
    if (!text || sending || disabled) return;
    onSend(text);
  };

  return (
    <Space.Compact style={{ width: "100%" }}>
      <Input.TextArea
        value={content}
        autoSize={{ minRows: 2, maxRows: 6 }}
        placeholder={placeholder}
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
}
