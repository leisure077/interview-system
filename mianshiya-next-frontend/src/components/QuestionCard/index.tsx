"use client";
import { Card, Tag } from "antd";
import Title from "antd/es/typography/Title";
import TagList from "@/components/TagList";
import MdViewer from "@/components/MdViewer";
import useAddUserSignInRecord from "@/hooks/useAddUserSignInRecord";
import "./index.css";

const DIFFICULTY_MAP: Record<number, { text: string; color: string }> = {
  1: { text: "简单", color: "green" },
  2: { text: "中等", color: "orange" },
  3: { text: "困难", color: "red" },
};

interface Props {
  question: API.QuestionVO;
}

/**
 * 题目卡片
 * @param props
 * @constructor
 */
const QuestionCard = (props: Props) => {
  const { question } = props;

  // 签到
  useAddUserSignInRecord();

  const difficulty = DIFFICULTY_MAP[question.priority ?? 0];

  return (
    <div className="question-card">
      <Card>
        <Title level={1} style={{ fontSize: 24 }}>
          {question.title}
          {difficulty && (
            <Tag color={difficulty.color} style={{ marginLeft: 8 }}>
              {difficulty.text}
            </Tag>
          )}
        </Title>
        <TagList tagList={question.tagList} />
        <div style={{ marginBottom: 16 }} />
        <MdViewer value={question.content} />
      </Card>
      <div style={{ marginBottom: 16 }} />
      <Card title="推荐答案">
        <MdViewer value={question.answer} />
      </Card>
      {question.answerAnalysis && (
        <>
          <div style={{ marginBottom: 16 }} />
          <Card title="答案解析">
            <MdViewer value={question.answerAnalysis} />
          </Card>
        </>
      )}
    </div>
  );
};

export default QuestionCard;
