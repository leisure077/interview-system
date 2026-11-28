"use client";

import "./moshi.css";

export type MoShiMood = "idle" | "thinking" | "speaking" | "celebrate";

interface Props {
  mood: MoShiMood;
  size?: number;
  className?: string;
}

/**
 * AI 导师「墨师」虚拟形象。
 *
 * 形状是平面几何的学者头（与站内用户头像同一套设计语言：墨绿 #26362d + 宣纸 #f5f5f0），
 * 四个状态由 Agent SSE 事件驱动切换：
 *   idle      会话空闲 / ping            —— 呼吸浮动 + 周期眨眼
 *   thinking  SSE step（模型/工具调用中） —— 头顶弧线旋转
 *   speaking  SSE delta（流式输出中）     —— 口型开合
 *   celebrate finish 且学生答对           —— 眯眼笑 + 粒子
 *
 * 形象不是装饰：它的状态就是后端 AgentLoop 执行进度的可视化。
 */
const MoShi = ({ mood, size = 64, className }: Props) => {
  return (
    <svg
      viewBox="0 0 128 128"
      width={size}
      height={size}
      className={`moshi moshi-${mood}${className ? ` ${className}` : ""}`}
      role="img"
      aria-label={`墨师（${mood}）`}
    >
      {/* 呆毛 */}
      <path d="M58 26 q6 -14 18 -8" stroke="#26362d" strokeWidth="5" fill="none" strokeLinecap="round" />
      {/* 脸 */}
      <circle cx="64" cy="66" r="40" fill="#26362d" />
      {/* 镜框高光，呼应"学者"人设 */}
      <path d="M44 52 a24 24 0 0 1 24 -18" stroke="#5DCAA5" strokeWidth="3" fill="none" opacity="0.55" />
      {/* 眼睛（idle 时眨眼） */}
      <g className="moshi-eyes">
        <circle className="moshi-eye" cx="52" cy="62" r="6" fill="#f5f5f0" />
        <circle className="moshi-eye" cx="76" cy="62" r="6" fill="#f5f5f0" />
      </g>
      {/* celebrate 专用：眯眼笑 */}
      <g className="moshi-happy-eyes">
        <path d="M46 62 h12" stroke="#f5f5f0" strokeWidth="3.5" strokeLinecap="round" />
        <path d="M70 62 h12" stroke="#f5f5f0" strokeWidth="3.5" strokeLinecap="round" />
      </g>
      {/* 嘴（speaking 时开合） */}
      <ellipse className="moshi-mouth" cx="64" cy="82" rx="9" ry="5" fill="#f5f5f0" />
      {/* thinking 专用：头顶旋转弧线 */}
      <g className="moshi-think-ring">
        <path
          className="moshi-think-arc"
          d="M42 34 a26 26 0 0 1 44 0"
          stroke="#5DCAA5"
          strokeWidth="5"
          fill="none"
          strokeLinecap="round"
        />
      </g>
      {/* celebrate 专用：粒子散射 */}
      <g className="moshi-sparks">
        <path d="M26 40 l4 -9 4 9" stroke="#97C459" strokeWidth="3" fill="none" strokeLinecap="round" strokeLinejoin="round" />
        <path d="M94 36 l4 -9 4 9" stroke="#97C459" strokeWidth="3" fill="none" strokeLinecap="round" strokeLinejoin="round" />
        <circle cx="22" cy="62" r="3" fill="#97C459" />
        <circle cx="106" cy="58" r="3" fill="#97C459" />
      </g>
    </svg>
  );
};

export default MoShi;
