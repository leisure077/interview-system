# AI 模拟面试功能设计与验证报告

> 2026-11-26 · 方案 A（分体式语音壳）落地：文本链路 + 确定性状态机 + 评估报告 + 语音壳（三层降级）

---

## 一、架构总览

```
┌────────────────────────── 前端（纯 I/O 适配层，可插拔）──────────────────────────┐
│  ASR: Web Speech Recognition ──识别即提交──┐        ┌── 分句流式 TTS: SpeechSynthesis │
│  （不可用 → 文字输入框，面板常驻）          │        │   （不可用 → 纯字幕模式）        │
│                                    ▼        ▼                                  │
└──────────────────── /agent/session/{id}/message SSE（复用对话通道，零新增契约）────┘
                                     ▼
┌────────────────────────── 后端 ────────────────────────────────────────────────┐
│  InterviewController                                                          │
│   ├ POST /interview/start            开题：标签过滤确定性抽题 → 计划落 configJson │
│   ├ GET  /interview/{id}/state       进度：与 prompt 装配共用同一套状态推导       │
│   ├ POST /interview/{id}/report      报告：SSE 流式生成 + 幂等回放 + 落库         │
│   └ GET  /interview/{id}/report      报告回访                                    │
│  AgentPromptFactory（INTERVIEW 分支）── 按 plan + 消息数装配面试官人设与本轮指令  │
│  AgentLoop / AiProvider ── 完全复用现有 harness（qwen-flash 实测无需改动）        │
└──────────────────────────────────────────────────────────────────────────────┘
```

**与「自研 harness」比赛定位的对齐点**：语音层不侵入对话契约——ASR/TTS 是纯前端 I/O
适配层，后端只认文字 SSE。将来替换百炼 Paraformer/CosyVoice 流式接口，只换
`voiceShell.ts` 两个类的实现，组件与后端均不动。

## 二、核心设计决策

### 1. 面试进度不落可变状态（确定性状态机）

面试进行到第几题、处于主回答轮还是追问轮，**不存在任何状态字段**，全部由
「计划（ai_session.configJson）+ 会话 USER 消息条数」纯函数推导（`InterviewPlanState.derive`）：

- 每题 2 轮：主回答（面试官点评 + 追问）→ 追问回答（点评 + 进入下一题）
- `questionIndex = userAnswers / 2`，`roundInQuestion = userAnswers % 2`
- 好处：崩溃/重启/重复请求都推不出矛盾状态；后端 prompt 装配、前端进度条、
  报告前置校验用同一套推导，天然一致。

### 2. 出题是流程不是生成

抽题由后端确定性完成（标签过滤 → 随机取 N 题写入计划快照），不让模型抽题：
题目可控、成本为零、可复现。模型只负责它擅长的事：点评、追问、过渡、评分。

### 3. 报告幂等

报告按 sessionId 唯一落库（`ai_interview_report`）；已生成过则回放缓存内容，
不重复生成、不重复扣额度。问答未全部完成时请求报告直接 400 拦截。

### 4. 三层降级（语音壳）

| 层 | 不可用时 | 用户感知 |
|---|---|---|
| ASR | 文字输入框（面板常驻） | 功能不受损，页面显示降级提示 |
| TTS | 纯字幕模式 | 文字照样流式上屏 |
| 都不可用 | 完整文字对话 | 同现有 AI 陪练体验 |

打断策略：播报期间自动暂停拾音（避免 TTS 回声被误识别），提供「打断」按钮；
播报结束自动恢复拾音。

## 三、验证结果（真实模型 qwen-flash，2026-11-26）

验证脚本：`.scripts/verify_interview.py`（可重复执行；沙箱独立端口 8102）

| # | 验证项 | 结果 | 实测数据 |
|---|---|---|---|
| 1 | 开题（Git 标签抽 2 题） | ✅ | sessionId=7ac25fd6…，题目命中 Git 专题 |
| 2 | 初始状态推导 | ✅ | phase=OPENING，第 1/2 题，totalAnswers=4 |
| 3 | 4 轮问答状态机推导 | ✅ | q1/r1 → q2/r0 → q2/r1 → FINISHED，逐轮精确 |
| 4 | 面试官流式输出 | ✅ | 每轮 0.8~2.4s，事件 meta/step/delta/done，点评+追问结构化 |
| 5 | 报告流式生成 | ✅ | 6.2s，1037 字，结构完整（总体评价/分维度/逐题点评/学习建议） |
| 6 | 综合分解析 | ✅ | 72/100（修复占位模板误解析后），随报告落库 |
| 7 | 报告落库回查 | ✅ | id=1，2601 字节，provider=gemini/qwen-flash，tokens 678/654 |
| 8 | 未完成拦截 | ✅ | 0/2 回答时请求报告 → 40000「面试问答尚未完成」 |

**发现并修复**：报告模型会把 prompt 里的「综合分：XX/100」占位模板原样输出，
宽松正则把模板里的 100 误当分数。修复：① 正则要求冒号后紧跟数字；
② prompt 明确「XX 用实际数字，不要照抄占位符」。

## 四、新增/改动文件清单

**后端**
- `sql/add_ai_interview_tables.sql` —— ai_interview_report 表（已在 3308 原生库执行）
- `agent/interview/InterviewPlan.java` —— 面试计划（configJson 序列化）
- `agent/interview/InterviewPlanState.java` —— 状态推导纯函数
- `model/entity/AiInterviewReport.java` + `mapper/AiInterviewReportMapper.java`
- `controller/InterviewController.java` —— 开题/进度/报告 SSE/回访
- `AgentPromptFactory.java` —— INTERVIEW 分支按状态装配人设与本轮指令
- `AgentService.java` —— 新增 saveConfigJson

**前端**
- `src/app/ai/interview/page.tsx` —— 开题配置页
- `src/components/InterviewRoom/index.tsx` —— 面试房间（进度条/记录/语音壳/报告）
- `src/components/InterviewRoom/voiceShell.ts` —— SentenceSplitter / TtsSpeaker / VoiceRecognizer
- `src/components/InterviewRoom/interview.css` —— 墨绿主题
- `src/libs/interviewApi.ts` —— 开题/进度/报告接口 + 报告 SSE 消费
- `src/app/ai/solve/page.tsx` —— 「AI 模拟面试」入口按钮

## 五、待办（P1/P2）

1. 语音壳接百炼流式接口（Paraformer-realtime ASR / CosyVoice TTS）——只换 voiceShell 实现
2. 面试会话列表页（当前可从对话历史列表按 type=INTERVIEW 过滤扩展）
3. P1 原有项：评测回归集 / rerank / 历史压缩 / prompt injection 防护
