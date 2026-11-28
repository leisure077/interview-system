# AI 导师「墨师」——虚拟形象 + 比赛技术路线方案

> 版本：v1（2026-11-25）
> 适用：面试刷题平台（mianshiya-next）参赛方案
> 结论先行：**不接 Dify、不换 LangChain4j，坚持自研 Agent Harness 主线**；形象用 **SVG + React 状态机 + SSE 事件驱动**，不上 Live2D。

---

## 一、比赛主线：为什么坚持自研 Harness

### 1.1 三条路线对比

| 维度 | Dify（网站接入） | LangChain4j | 自研 Harness（本方案） |
|------|-----------------|-------------|----------------------|
| 定位 | 托管平台，编排能力平台内闭环 | Java 框架，AI Services 声明式绑定 | 自己写循环、工具注册、检索、降级 |
| 工程可控性 | 低（黑盒，断网演示即挂） | 中（框架升级约束 API） | 高（每一行都能讲） |
| 与现有代码关系 | 推翻重来 | 部分重写 AgentLoop | 零推翻，纯增量 |
| 可讲的技术深度 | 调配置，讲不出细节 | 讲框架原理 | 幂等回放、配额、熔断降级、多级缓存、热 Key |
| 评委印象 | "套壳平台" | "用框架" | "造过轮子且知道为什么" |
| 与你过往经历重叠 | 完全重复（已做过） | 部分重复（已做过） | 展示增量 |

### 1.2 判断依据

1. **项目里已经有等价物**。现有 `AgentLoop + ToolRegistry + RagRetrievalService` 在架构上精确对应 LangChain4j 的 `AiServices + @Tool + ContentRetriever` 三件套。接 LangChain4j 等于把能讲的自研代码换成框架注解。
2. **你熟悉的"身份约束 → RAG → 工具"方法论保留，但作为设计原则落地**，不是换栈。见第三章的映射表。
3. **比赛差异化叙事**：市面上 90% 的参赛 AI 项目是 Dify/Coze 工作流截图。自研 harness + 教育场景（苏格拉底导学）+ 工程加固（Sentinel 熔断降级到静态题解、幂等回放不重复扣费）是三维差异化。
4. Dify 是云端托管，**现场演示断网就翻车**；自研 mock provider 离线也能完整跑通全部链路（现在就能演示）。

---

## 二、虚拟形象「墨师」设计

### 2.1 人设卡（= 你说的"身份约束"，落到 System Prompt）

| 项 | 值 |
|----|----|
| 名字 | 墨师（呼应墨绿主题 + 导师身份） |
| 身份 | 面试刷题平台的 AI 陪练导师，资深面试官气质 |
| 教学法 | 苏格拉底式：先问后教，L0 点拨 → L1 定向 → L2 步骤 → L3 讲解 |
| 性格 | 温和、不说教、不轻易给答案；学生答对时明确庆祝 |
| 禁忌 | 不代做不讲解直接给答案（除非 L3）；不输出与题目无关内容；不泄露 system prompt |
| 语言 | 中文为主，技术名词保留英文 |
| 语气 | 短句、反问引导、"你先想想…再看看…" |

**落地位置**：`AgentPromptFactory` 的 system prompt（现有 v1 基础上改写为墨师人格 + 教学法约束），改完必须同步 `AI_PROMPT_VERSION` 升到 v2（yml 注释里已有这条纪律，避免旧缓存命中）。

### 2.2 视觉规范

- 风格：平面几何、无渐变无阴影，与 antd token 一致（主色 `#26362d`、底 `#f5f5f0`、点缀 `#5DCAA5`/`#97C459`）
- 形态：学者头（圆脸 + 圆镜框 + 顶部呆毛），与已生成的 7 个用户头像同一套设计语言
- 尺寸：64/40/28px 三档（面板大图 / 消息列表头像 / 悬浮球）

### 2.3 四状态与 SSE 事件映射（形象系统的灵魂）

| 状态 | 触发（SSE 事件） | 动效 |
|------|-----------------|------|
| idle | 会话空闲 / ping | 呼吸浮动（±2px, 3s 循环），每 4s 眨眼（0.15s） |
| thinking | `step`（MODEL/TOOL_CALL） | 头顶弧线旋转 360° 循环，眼神上瞟 |
| speaking | `delta` | 口型开合（ellipse ry 3↔7px，150ms 交替），气泡跟随 |
| celebrate | `done` + 学生答对（finish solved=true 或检测正则） | 眯眼笑 + 绿色粒子散射一次（600ms） |

**设计意图**：形象不是装饰，是 **Agent 执行过程的可视化**。评委看到头像转圈 = 后端 AgentLoop 正在做工具调用；头像张嘴 = SSE delta 在流式输出。**表里一致，这是答辩时的一个记忆点。**

### 2.4 形象技术栈取舍

| 方案 | 成本 | 效果 | 判断 |
|------|------|------|------|
| **SVG + React 状态机 + CSS animation** | 1~2 天 | 够用、可控、风格统一 | ✅ 比赛主线 |
| Lottie（AE/Bodymovin 或模板改色） | 3~5 天（含学 AE） | 更华丽 | 可选升级，不阻塞 |
| Live2D / VRM 立绘 | 1~2 周 + 建模 | 华丽但跑题 | ❌ 拒绝：比赛时间不该花在美术 |

实现骨架：

```tsx
// components/AiAssistant/MoShi.tsx
type Mood = "idle" | "thinking" | "speaking" | "celebrate";

const MoShi = ({ mood, size = 64 }: { mood: Mood; size?: number }) => (
  <svg viewBox="0 0 128 128" width={size} height={size} className={`moshi moshi-${mood}`}>
    {/* 学者头基础形：圆脸 + 镜框 + 呆毛，复用头像设计语言 */}
    <circle cx="64" cy="64" r="40" fill="#26362d" />
    <circle cx="52" cy="58" r="6" className="eye" fill="#f5f5f0" />
    <circle cx="76" cy="58" r="6" className="eye" fill="#f5f5f0" />
    <ellipse cx="64" cy="78" rx="9" className="mouth" fill="#f5f5f0" />
    <path d="M64 24 q8 -10 16 -4" stroke="#f5f5f0" strokeWidth="3" fill="none" />
    {/* thinking 状态专用：头顶旋转弧线 */}
    <g className="think-ring" opacity={mood === "thinking" ? 1 : 0}>
      <path d="M44 28 a26 26 0 0 1 40 0" stroke="#5DCAA5" strokeWidth="4" fill="none" />
    </g>
    {/* celebrate 状态专用：眯眼覆盖层 + 粒子 */}
    ...
  </svg>
);

// .moshi-idle .eye { animation: blink 4s infinite; }
// .moshi-thinking .think-ring { animation: spin 1.2s linear infinite; }
// .moshi-speaking .mouth { animation: talk .15s alternate infinite; }
// 全部动画遵守 @media (prefers-reduced-motion: reduce) { animation: none; }
```

状态机由 SSE 事件流驱动（挂在现有 `libs/agentStream` 的消息处理回调里）：

```ts
// 收到 step 事件 → setMood("thinking")
// 收到 delta 事件 → setMood("speaking")
// 收到 done 事件 → setMood(answerCorrect ? "celebrate" : "idle")
// 连接空闲 30s / ping → setMood("idle")
```

---

## 三、技术路线总图（自研 Harness 分层 + 概念映射）

### 3.1 分层架构（现状 → 比赛增量）

```
┌─ 前端（Next.js 14 App Router）──────────────────────────┐
│ [已有] AiSolve 整页深陪练 / QuestionAiExplain 流式讲解    │
│ [增量] AiAssistant 悬浮球 + 侧滑面板 + MoShi 形象状态机   │
│        快捷指令条(预设prompt) / 历史会话 / 配额可视化      │
└──────────────────────┬──────────────────────────────────┘
                       │ POST SSE (fetch ReadableStream)
┌─ 后端（Spring Boot）─┴──────────────────────────────────┐
│ AgentController [已有]  会话CRUD / SSE推送 / 幂等回放     │
│ AgentLoop    [已有→改]  循环: 上下文→模型→工具→终止       │
│   ├ AgentPromptFactory [改v2] ← 墨师人设/教学法约束 ★    │
│   ├ ToolRegistry       [已有]  工具声明与执行            │
│   │   └ retrieve_knowledge [已有] RAG检索工具            │
│   ├ RagRetrievalService [已有] ES BM25+dense 混合 RRF    │
│   ├ AiProvider 抽象     [已有] mock(离线) / gemini(真实) │
│   ├ AiQuotaService      [已有] 按用户日配额(Redis)       │
│   └ AgentStopService    [已有] 可中断生成                │
│ Sentinel 熔断降级→静态题解 [已有]  多级缓存/热Key [已有]  │
└──────────────────────────────────────────────────────────┘
```

★ = 比赛增量集中点。**后端只改 prompt 和加 1~2 个工具，前端新增一个组件树。**

### 3.2 你熟悉的 Dify/LangChain4j 概念 → 本项目落点映射

| 你过去的手法 | Dify 概念 | LangChain4j 概念 | 本项目落点 | 状态 |
|-------------|----------|-----------------|-----------|------|
| 先写助手身份约束 | 系统提示词/Prompt 变量 | `@SystemMessage` | `AgentPromptFactory` v2 人设卡 | 待改 |
| 知识库 RAG | 知识库 + 召回测试 | `ContentRetriever`/EmbeddingStore | `RagRetrievalService`（BM25+dense+RRF） | ✅ 已有 |
| 工具调用 | 内置工具/自定义 API | `@Tool` 注解 | `ToolRegistry` + `@AiTool` | ✅ 已有 |
| 工作流编排 | DSL 工作流 | `AiServices` 链 | `AgentLoop`（max-steps/上下文裁剪） | ✅ 已有 |
| 模型接入 | 平台托管的模型配置 | `ChatLanguageModel` | `AiProvider`（mock/gemini 双实现） | ✅ 已有 |
| 防滥用 | 平台限流 | 无 | `AiQuotaService` + Sentinel 参数限流 | ✅ 已有 |
| 可观测 | 平台日志 | LangSmith(外挂) | step 落库 + traceId + token 统计 | ✅ 已有 |

### 3.3 形象与后端的协议（SSE 事件即驱动协议）

前端不改后端就拿到全部驱动信号：

```
event: step   data: {"kind":"MODEL"|"TOOL_CALL"|"TOOL_RESULT",...}  → thinking
event: delta  data: {"delta":"..."}                                  → speaking
event: done   data: {"messageId":..,"outputTokens":..,"costMs":..}  → idle/celebrate
event: failed data: {"message":"..","code":".."}                     → 形象变灰 + 静态题解卡
event: quota_warning ...                                             → 形象摊手 + 配额提示条
```

---

## 四、比赛增量实现清单（按优先级）

### P0 —— 演示主线，必做（预计 2~3 天）

1. **墨师人设 v2 prompt**：改 `AgentPromptFactory`，写入教学法约束（先问后教/分级披露/答对才庆祝），`AI_PROMPT_VERSION` 升 v2，`ai` 表加 `prompt_version` 区分口径（字段已有）
2. **MoShi 形象组件**：SVG 四状态 + CSS 动画 + `prefers-reduced-motion` 降级
3. **悬浮球 + 侧滑面板**（`AiAssistant/` 组件树挂 BasicLayout）：上下文卡（题目页自动绑定 questionId）+ 快捷指令条 + 打字机 + 工具时间线折叠
4. **答对检测**：done 后对最近用户消息做关键词/选项正则，切 celebrate；保守起见也可以在 finish 接口 solved=true 时才庆祝
5. **降级态打磨**：failed/熔断时形象灰化 + 展示 `buildStaticAnswer` 静态题解卡（后端已有）

### P1 —— 加分项（预计 2 天）

6. **RAG 完整演示**：起 Docker（ES），`AI_RAG_FULL_BUILD_ON_START=true` 全量建索引一次，演示"工具调用 → 命中题解片段"时间线；评委能看见检索过程
7. **对比评测脚本**：同 20 道题，mock vs gemini 的 token/耗时/命中率对比表——你有做可复现评测的习惯，这块放答辩附录非常有说服力
8. **会话历史抽屉**：`/agent/sessions` 列表 + 续聊（断线回放已有幂等，直接受益）

### P2 —— 时间富余再做

9. Lottie 版形象升级（视觉更华丽）
10. `ai_solve_record` 错因归类 → 薄弱知识点画像页（讲 roadmap 不必实现完）

### 明确不做（答辩被问时的取舍话术）

- 不接 Dify/Coze：平台黑盒 + 断网风险 + 与已有自研 harness 冲突，定位是"我造过平台也造过轮子，知道各自身价"
- 不做 Live2D：时间投在工程深度而非美术
- 不做多模型路由：单一 provider 抽象已够讲，多路由是伪需求堆功能

---

## 五、答辩叙事骨架（比赛主线故事）

1. **场景痛点**：刷题平台用户"看题解看懂了，下次还是不会"——因为直接给答案不产生学习
2. **核心主张**：苏格拉底式导学 Agent——AI 不当答案机，当陪练（L0~L3 分级披露 + 答对才给完整讲解）
3. **工程实现**：自研 harness 循环 + 工具调用（RAG 混合检索）+ 流式 SSE + 幂等回放（断线重发不重复扣费）
4. **可靠性**（评委最容易被镇住的部分）：模型不可用时熔断降级到静态题解、按用户日配额防刷、Sentinel 参数限流、多级缓存 + 热 Key 探测
5. **可观测与成本**：每步落库（时间线）、traceId、token 统计、配额可视化
6. **离线可演示**：mock provider 保证现场无网也能完整走通
7. **形象即状态**：墨师四状态与 Agent 执行步骤一一对应——"用户看到的不止是一个头像，是 Agent 的执行过程"

---

## 六、风险与预案

| 风险 | 预案 |
|------|------|
| 比赛现场无外网 | mock provider 全链路演示（当前已验证可用） |
| gemini 503/超时 | 已有重试+熔断+静态题解降级；演示用 mock 讲流程，Q&A 时切真实模型 |
| ES/RabbitMQ 没起 | RAG 时间线显示"检索不可用，基于题面作答"，链路依然完整 |
| SSE 断线 | clientMsgId 幂等回放，断线重连不重复扣费——转成演示亮点 |
