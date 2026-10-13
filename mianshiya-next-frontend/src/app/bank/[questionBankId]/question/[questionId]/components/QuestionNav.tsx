"use client";
import { Button } from "antd";
import {
  ArrowLeftOutlined,
  ArrowRightOutlined,
  ProfileOutlined,
} from "@ant-design/icons";
import { useRouter } from "next/navigation";

interface Props {
  bankId: number;
  itemIds: string[];
  selectedId: string;
}

/**
 * 题目导航条：上一题 / 下一题 / 返回目录。
 */
export default function QuestionNav({ bankId, itemIds, selectedId }: Props) {
  const router = useRouter();
  const idx = itemIds.indexOf(selectedId);
  if (idx < 0) {
    return null;
  }
  const go = (i: number) =>
    router.push(`/bank/${bankId}/question/${itemIds[i]}`);
  const hasPrev = idx > 0;
  const hasNext = idx < itemIds.length - 1;

  return (
    <div className="question-nav">
      <Button
        icon={<ProfileOutlined />}
        onClick={() => router.push(`/bank/${bankId}`)}
      >
        返回目录
      </Button>
      <Button
        icon={<ArrowLeftOutlined />}
        disabled={!hasPrev}
        onClick={() => go(idx - 1)}
      >
        上一题
      </Button>
      <Button
        type="primary"
        disabled={!hasNext}
        onClick={() => go(idx + 1)}
      >
        下一题
        <ArrowRightOutlined />
      </Button>
      <span className="question-nav-progress">
        第 {idx + 1} / {itemIds.length} 题
      </span>
    </div>
  );
}
