"use client";
import { useEffect, useState } from "react";
import { Button, Card, message, Radio, Space } from "antd";
import {
  getQuestionPracticeStatusUsingGet,
  recordPracticeUsingPost,
} from "@/api/userQuestionPracticeController";
import { useSelector } from "react-redux";
import { RootState } from "@/stores";

interface Props {
  questionId: number;
}

const MASTERY_OPTIONS = [
  { label: "不熟悉", value: 1 },
  { label: "熟悉", value: 2 },
  { label: "掌握", value: 3 },
];

const PracticeControls = (props: Props) => {
  const { questionId } = props;
  const loginUser = useSelector((state: RootState) => state.loginUser);
  const [status, setStatus] = useState<number>(0);
  const [masteryLevel, setMasteryLevel] = useState<number>(0);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (!loginUser.id) return;
    getQuestionPracticeStatusUsingGet({ questionId })
      .then((res) => {
        if (res.data) {
          setStatus(res.data.status ?? 0);
          setMasteryLevel(res.data.masteryLevel ?? 0);
        }
      })
      .catch(() => {});
  }, [questionId, loginUser.id]);

  if (!loginUser.id) {
    return null;
  }

  const handleRecord = async (newStatus?: number, newMastery?: number) => {
    setLoading(true);
    try {
      await recordPracticeUsingPost({
        questionId,
        status: newStatus ?? status,
        masteryLevel: newMastery ?? masteryLevel,
      });
      if (newStatus !== undefined) setStatus(newStatus);
      if (newMastery !== undefined) setMasteryLevel(newMastery);
      message.success("记录成功");
    } catch {
      message.error("记录失败");
    } finally {
      setLoading(false);
    }
  };

  return (
    <Card title="练习记录" style={{ marginTop: 16 }}>
      <Space direction="vertical" size="middle" style={{ width: "100%" }}>
        <div>
          <span style={{ marginRight: 12 }}>
            状态：
            {status === 0 && "未开始"}
            {status === 1 && "进行中"}
            {status === 2 && "已完成"}
          </span>
          {status !== 2 && (
            <Button
              type="primary"
              size="small"
              loading={loading}
              onClick={() => handleRecord(2)}
            >
              标记完成
            </Button>
          )}
        </div>
        <div>
          <span style={{ marginRight: 12 }}>掌握程度：</span>
          <Radio.Group
            value={masteryLevel || undefined}
            onChange={(e) => handleRecord(undefined, e.target.value)}
            disabled={loading}
          >
            {MASTERY_OPTIONS.map((opt) => (
              <Radio.Button key={opt.value} value={opt.value}>
                {opt.label}
              </Radio.Button>
            ))}
          </Radio.Group>
        </div>
      </Space>
    </Card>
  );
};

export default PracticeControls;
