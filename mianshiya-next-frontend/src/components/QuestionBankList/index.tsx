"use client";
import { ArrowRightOutlined, BookOutlined } from "@ant-design/icons";
import { Avatar, Card, List, Typography } from "antd";
import Link from "next/link";
import "./index.css";

interface Props {
  questionBankList: API.QuestionBankVO[];
}

/**
 * 题库列表组件
 * @param props
 * @constructor
 */
const QuestionBankList = (props: Props) => {
  const { questionBankList = [] } = props;

  const questionBankView = (questionBank: API.QuestionBankVO) => {
    return (
      <Card className="question-bank-card">
        <Link href={`/bank/${questionBank.id}`}>
          <div className="question-bank-card-content">
            <Avatar
              src={questionBank.picture}
              icon={!questionBank.picture && <BookOutlined />}
              size={46}
              shape="square"
            />
            <div className="question-bank-copy">
              <div className="question-bank-title">{questionBank.title}</div>
              <Typography.Paragraph type="secondary" ellipsis={{ rows: 1 }}>
                {questionBank.description || "系统梳理核心知识与高频问题"}
              </Typography.Paragraph>
            </div>
            <ArrowRightOutlined className="question-bank-arrow" />
          </div>
        </Link>
      </Card>
    );
  };

  return (
    <div className="question-bank-list">
      <List
        grid={{
          gutter: 16,
          column: 4,
          xs: 1,
          sm: 2,
          md: 3,
          lg: 4,
          xl: 4,
        }}
        dataSource={questionBankList}
        renderItem={(item) => <List.Item>{questionBankView(item)}</List.Item>}
      />
    </div>
  );
};

export default QuestionBankList;
