# AI 功能商业化优化与 AI 面试方案

> 2026-11-26 · 基于 AI 解题助手全链路实测验证结果

---

## 一、AI 解题助手验证结果（真实模型 qwen-flash）

验证脚本：`C:/Users/16078/.workbuddy/tmp/verify_solve_assistant.py`（可重复执行）

| # | 验证项 | 结果 | 实测数据 |
|---|---|---|---|
| 1 | 登录 + 配额快照 | ✅ | dailyTurns=200 / remainingTokens=200000 |
| 2 | 建 SOLVE 会话 | ✅ | id=8c4fb32c… |
| 3 | SSE 流式第 1 轮 | ✅ | 事件序列 meta→step→delta×10→done，耗时 7.1s |
| 4 | 真实模型输出 | ✅ | provider=gemini / model=qwen-flash，234 字，内容专业（rebase vs merge） |
| 5 | 多轮上下文连续 | ✅ | 第 2 轮"就你刚才说的 rebase 展开"回答精准承接，281 字 |
| 6 | Agent 工具链 | ✅ | 第 2 轮 step=4（触发 TOOL 步骤），会话落库 roles=USER/ASSISTANT/USER/ASSISTANT/TOOL/ASSISTANT |
| 7 | 配额扣减 | ✅ | usedTurns 0→2，usedTokens 0→2107，精确对应两轮 |
| 8 | Token 统计 | ✅ | done meta 带 inputTokens=675 / outputTokens=134 / costMs=6561 |

### 验证中发现的两个短板（作为优化输入）

1. **RAG 工具触发不稳定**：第 1 轮（对口问题）step=1 没调工具，第 2 轮才触发——工具诱导依赖模型自觉，商业化需要更确定性的检索策略。
2. **RAG 可观测性缺失**：done 事件不带 ragHits / 引用来源，用户看不到"墨师参考了什么"，运营也无法统计检索质量。

---

## 二、商业级优化方案（按优先级）

### P0（本周，直接影响演示质量）

| # | 项 | 做法 | 工作量 |
|---|---|---|---|
| 1 | **真实 Embedding 替换** | 实现 `BailianEmbeddingProvider`（百炼 text-embedding-v3，1024 维，OpenAI 兼容 /embeddings 协议，照 GeminiAiProvider 思路写），`mianshiya.ai.embedding.provider=bailian` 切换；`AI_RAG_FULL_BUILD_ON_START=true` 重建一次索引。**mock 哈希向量语义噪声是当前 RAG 命中不准的最大根因** | 0.5 天 |
| 2 | **RAG 可观测性 + 引用上屏** | done meta 增加 `ragHits[]`（chunkId / 题目标题 / score）；前端气泡尾部渲染"参考来源"折叠卡片 | 0.5 天 |
| 3 | **检索策略确定性** | 面向 SOLVE 会话：把"题面关键词自动检索"做成 harness 显式步骤（进会话即预检索 top5 注入上下文），不依赖模型自觉调工具；模型仍可按需补检索 | 0.5 天 |

### P1（比赛前）—— 2026-11-26 全部完成

4. **Rerank 精排**：RRF 融合后接百炼 gte-rerank-v2 取 top5。✅ 回归集 Recall@5 93.8%→100%、MRR 0.896→0.919（`docs/RAG检索评测报告.md`）。
5. **评测回归集**：20 个 golden query（对口 8/近似 8/无关 4），`.scripts/eval_rag.py` 跑 Recall@5 + MRR。✅
6. **长会话压缩**：>12 轮时把滑窗外历史压成摘要固定放 System 位，增量合并、失败降级。✅ A/B：实验组第 14 轮能回忆第 1 轮信息，对照组不能（`docs/长会话压缩设计与验证报告.md`）。
7. **Prompt Injection 防护**：围栏 + 规则**单独使用被 qwen-flash 绕过**，改为三层（入口净化 / 围栏 / 出口守卫）后同载荷通过。✅ 顺带修复题目增量同步链路从未装配、删题被重新索引两个真 bug（`docs/PromptInjection防护设计与验证报告.md`）。

### P2（演示后演进）

8. 多模型评测对比（qwen3.8 / glm / deepseek，AI_PROMPT_VERSION 隔离已有）；语义缓存（同题高频问题直接返回缓存回答降成本）。

---

## 三、AI 面试功能：两个方案对比

### 共同地基（两方案共用，与选型无关）

后端地基已存在：`AgentSessionType.INTERVIEW` 枚举 + `AgentPromptFactory` 面试官人设分支已预留，只需解除 AgentController 一期限制。框架内容：

- **面试流程状态机**：开场 → 按岗位/难度出题（题库 tag 过滤）→ 追问 2~3 轮 → 下一题（共 5 题）→ 总结评分
- **评分落库**：新增 `InterviewReportTool`，写 `ai_interview_report` 表（维度 JSON：基础/深度/表达/追问应对），复用配额体系
- **前端面试模式页**：全屏对话 + 墨师形象 + 实时字幕 + 题目进度条 + 结束报告页

---

### 方案 A：分体式语音壳（ASR → 现有文本 Agent → 分句流式 TTS）⭐ 推荐

```
麦克风 ─流式音频→ ASR(Paraformer-realtime, WebSocket)
                              ↓ 句子级文字上屏
              现有 AgentLoop + INTERVIEW 人设（SSE 流式，零改动复用）
                              ↓ delta 按句切分
              TTS(CosyVoice 流式) → 扬声器边生成边播
                              ↓
              墨师形象口型动画 + 字幕同步
```

- **实时性**：端到端 ~1.5~3s（ASR 300ms + LLM 首 token ~1s + TTS 首 chunk ~300ms），句子级流水线，观感接近实时
- **打断**：前端 VAD 音量阈值检测用户开口 → 自动暂停 TTS + 中止 SSE，重新进入聆听
- **降级链路（三层）**：ASR 不可用 → 文字输入框（现有面板）；TTS 不可用 → 纯字幕模式；都不支持 → 完整文字对话
- **成本**：qwen-flash 生成 + paraformer/cosyvoice 按量计费，一场 5 题面试约 ¥0.1~0.3
- **工作量**：后端 2~3 天（解锁 INTERVIEW + 面试状态机 + ASR/TTS 两条 WebSocket 代理），前端 2~3 天（录音机 / 音频播放队列 / 字幕 / 面试 UI）
- **答辩叙事**：⭐⭐⭐⭐⭐ 全链路自研——"我自研了 Agent harness，语音层作为独立 I/O 适配层可插拔降级"，与比赛定位完全一致；ASR/TTS 都是标准接口，哪一家坏了换一家即可

### 方案 B：端到端实时语音（qwen-omni realtime / Gummy，语音进语音出）

```
麦克风 ─WebRTC/WS 双向音频流→ 百炼实时语音模型（语音到语音 <1s，原生打断）
                                     ↑ system prompt 注入题目与面试官人设
              后端仅编排：会话落库 / 配额 / 评分报告（harness 被架空）
```

- **实时性**：⭐⭐⭐⭐⭐ 真·语音级实时 <1s，支持自然打断、语气语调理解
- **视频扩展**：qwen-omni 支持视频帧输入，可演进为"看着摄像头答题"的全真面试
- **成本**：⭐⭐ token 消耗是文本方案数倍，依赖单一厂商 SDK
- **工作量**：后端 3~4 天（实时 WS 网关 + 音频转码），前端 3~4 天（WebRTC / AudioWorklet 采集播放）
- **答辩叙事**：⭐⭐ 对话决策被模型接管，自研 harness 价值被架空，面试官问"你的 Agent 架构体现在哪"时难以回答

### 结论

**选方案 A**。理由：与"自研 harness"的比赛定位强一致；三层降级天然覆盖"语音→文字"要求；组件各自可替换可评测；方案 B 的实时优势在演示场景（人对着屏幕答题）收益有限，作为 P2 演进项记录在路线图里即可。

---

## 四、实施顺序建议

1. **P0 优化三件套**（embedding 真模型 + RAG 引用上屏 + 确定性检索）——2 天，解题助手先达到"商业级演示"标准
2. **AI 面试方案 A 落地**——先文本链路（解锁 INTERVIEW + 状态机 + 报告），再叠加 ASR/TTS 语音壳
3. **评测回归集**贯穿两期，每步改动可度量
