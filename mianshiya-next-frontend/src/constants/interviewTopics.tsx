import type { ReactNode } from "react";
import {
  IdcardOutlined,
  MoneyCollectOutlined,
  PieChartOutlined,
  ProjectOutlined,
  SmileOutlined,
  SoundOutlined,
  TeamOutlined,
} from "@ant-design/icons";

export interface InterviewTopic {
  key: string;
  title: string;
  badges: string[];
  desc: string;
  icon: ReactNode;
  /** 卡片图标底色 */
  accent: string;
}

/**
 * 专项练习题目：面试频道与练习房间共用一份定义，
 * 避免两处文案/路由 key 漂移。
 */
export const INTERVIEW_TOPICS: InterviewTopic[] = [
  {
    key: "self-intro",
    title: "自我介绍",
    badges: ["大厂"],
    desc: "帮你构思有竞争力的自我介绍",
    icon: <SmileOutlined />,
    accent: "#e2edff",
  },
  {
    key: "project",
    title: "项目介绍",
    badges: ["大厂"],
    desc: "训练有亮点的项目介绍及追问应对",
    icon: <ProjectOutlined />,
    accent: "#e8f0fe",
  },
  {
    key: "salary",
    title: "薪资谈判",
    badges: ["大厂", "外企"],
    desc: "锻炼谈薪技巧，助你争取目标薪资",
    icon: <MoneyCollectOutlined />,
    accent: "#fdf1e3",
  },
  {
    key: "personal",
    title: "个人信息题",
    badges: ["大厂", "央国企"],
    desc: "教你用面试思维应对个人信息题",
    icon: <IdcardOutlined />,
    accent: "#e8f0ff",
  },
  {
    key: "scenario",
    title: "情景题",
    badges: ["大厂", "央国企"],
    desc: "深入讲解，助你学会情景题面试技巧",
    icon: <TeamOutlined />,
    accent: "#e5eeff",
  },
  {
    key: "analysis",
    title: "综合分析",
    badges: ["央国企", "银行"],
    desc: "熟练此类特殊题型，学会综合分析思路",
    icon: <PieChartOutlined />,
    accent: "#efeafb",
  },
  {
    key: "impromptu",
    title: "即兴演讲",
    badges: ["央国企", "银行"],
    desc: "深度锻炼表达能力，轻松应对此类考题",
    icon: <SoundOutlined />,
    accent: "#e8f0fe",
  },
];

export const findInterviewTopic = (key?: string | null) =>
  INTERVIEW_TOPICS.find((topic) => topic.key === key) ?? INTERVIEW_TOPICS[0];
