"use client";

import { useEffect, useState } from "react";
import { usePathname, useRouter } from "next/navigation";
import { Button } from "antd";
import { ArrowLeftOutlined } from "@ant-design/icons";

const STORAGE_KEY = "ai:lastBank";

interface BankInfo {
  id: number;
  title?: string;
}

/**
 * 返回所属题库导航
 * <p>
 * 题库题目页可直接传入 bankId/bankTitle；普通题目页没有题库上下文，
 * 从 sessionStorage 里读取最近访问的题库（由题库页写入）。
 */
export default function BackToBankLink(props: { bankId?: number; bankTitle?: string }) {
  const router = useRouter();
  const pathname = usePathname();
  const [bank, setBank] = useState<BankInfo | null>(
    props.bankId ? { id: props.bankId, title: props.bankTitle } : null,
  );

  useEffect(() => {
    let info: BankInfo | null = null;
    if (props.bankId) {
      info = { id: props.bankId, title: props.bankTitle };
    } else {
      try {
        const raw = sessionStorage.getItem(STORAGE_KEY);
        if (raw) info = JSON.parse(raw) as BankInfo;
      } catch {
        info = null;
      }
      if (!info) {
        const matched = pathname?.match(/^\/bank\/(\d+)/);
        if (matched) {
          info = { id: Number(matched[1]) };
        }
      }
    }
    if (info) {
      setBank(info);
      try {
        sessionStorage.setItem(STORAGE_KEY, JSON.stringify(info));
      } catch {
        // 隐私模式等场景写入失败时忽略
      }
    }
  }, [props.bankId, props.bankTitle, pathname]);

  if (!bank) {
    return null;
  }

  return (
    <div style={{ marginBottom: 12 }}>
      <Button
        type="link"
        size="small"
        style={{ paddingInline: 0 }}
        icon={<ArrowLeftOutlined />}
        onClick={() => router.push(`/bank/${bank.id}`)}
      >
        返回题库{bank.title ? ` ${bank.title}` : ""}
      </Button>
    </div>
  );
}
