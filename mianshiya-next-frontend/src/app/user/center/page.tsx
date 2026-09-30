"use client";
import { Avatar, Card, Col, Descriptions, Row, Space, Statistic, Tag, Typography } from "antd";
import { CalendarOutlined, IdcardOutlined, SafetyCertificateOutlined } from "@ant-design/icons";
import { useSelector } from "react-redux";
import { RootState } from "@/stores";
import Title from "antd/es/typography/Title";
import Paragraph from "antd/es/typography/Paragraph";
import { useEffect, useState } from "react";
import CalendarChart from "@/app/user/center/components/CalendarChart";
import { getPracticeStatsUsingGet } from "@/api/userQuestionPracticeController";
import "./index.css";

/**
 * 用户中心页面
 * @constructor
 */
export default function UserCenterPage() {
  // 获取登录用户信息
  const loginUser = useSelector((state: RootState) => state.loginUser);
  // 便于复用，新起一个变量
  const user = loginUser;
  // 控制菜单栏的 Tab 高亮
  const [activeTabKey, setActiveTabKey] = useState<string>("record");
  // 刷题统计
  const [practiceStats, setPracticeStats] = useState<API.UserPracticeStatsVO>({});

  useEffect(() => {
    if (!loginUser.id) return;
    getPracticeStatsUsingGet().then((res) => {
      if (res.data) {
        setPracticeStats(res.data);
      }
    }).catch(() => {});
  }, [loginUser.id]);

  const formatTime = (seconds?: number) => {
    if (!seconds) return "0 分钟";
    const hours = Math.floor(seconds / 3600);
    const minutes = Math.floor((seconds % 3600) / 60);
    if (hours > 0) return `${hours} 小时 ${minutes} 分钟`;
    return `${minutes} 分钟`;
  };

  return (
    <div id="userCenterPage" className="max-width-content">
      <Row gutter={[16, 16]}>
        <Col xs={24} md={6}>
          <Card style={{ textAlign: "center" }}>
            <Avatar src={user.userAvatar} size={72} />
            <div style={{ marginBottom: 16 }} />
            <Card.Meta
              title={
                <Title level={4} style={{ marginBottom: 0 }}>
                  {user.userName}
                </Title>
              }
              description={
                <Paragraph type="secondary">{user.userProfile}</Paragraph>
              }
            />
          </Card>
        </Col>
        <Col xs={24} md={18}>
          <Card
            tabList={[
              {
                key: "record",
                label: "刷题记录",
              },
              {
                key: "profile",
                label: "账号信息",
              },
            ]}
            activeTabKey={activeTabKey}
            onTabChange={(key: string) => {
              setActiveTabKey(key);
            }}
          >
            {activeTabKey === "record" && (
              <>
                <Row gutter={16} style={{ marginBottom: 16 }}>
                  <Col span={6}>
                    <Statistic title="已练习" value={practiceStats.practicedCount ?? 0} suffix="题" />
                  </Col>
                  <Col span={6}>
                    <Statistic title="已完成" value={practiceStats.completedCount ?? 0} suffix="题" />
                  </Col>
                  <Col span={6}>
                    <Statistic title="已掌握" value={practiceStats.masteredCount ?? 0} suffix="题" />
                  </Col>
                  <Col span={6}>
                    <Statistic title="总用时" value={formatTime(practiceStats.totalTimeSpent)} />
                  </Col>
                </Row>
                <CalendarChart />
              </>
            )}
            {activeTabKey === "profile" && (
              <div className="profile-panel">
                <Typography.Title level={4}>个人资料</Typography.Title>
                <Typography.Paragraph type="secondary">
                  这里汇总你的基础账号信息，学习记录会与当前账号持续关联。
                </Typography.Paragraph>
                <Descriptions column={1} bordered size="middle">
                  <Descriptions.Item label={<Space><IdcardOutlined />用户 ID</Space>}>
                    {user.id ?? "--"}
                  </Descriptions.Item>
                  <Descriptions.Item label={<Space><SafetyCertificateOutlined />账号角色</Space>}>
                    <Tag color={user.userRole === "admin" ? "gold" : "blue"}>
                      {user.userRole === "admin" ? "管理员" : "普通用户"}
                    </Tag>
                  </Descriptions.Item>
                  <Descriptions.Item label={<Space><CalendarOutlined />注册时间</Space>}>
                    {user.createTime ? new Date(user.createTime).toLocaleDateString("zh-CN") : "--"}
                  </Descriptions.Item>
                </Descriptions>
              </div>
            )}
          </Card>
        </Col>
      </Row>
    </div>
  );
}
