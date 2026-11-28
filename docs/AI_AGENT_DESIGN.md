# AI 面试 & AI 解题 —— Agent 化商业级设计方案

> 面向 `mianshiya-next` 的第四阶段：在现有「单题 AI 讲解」之上，构建一个可编排、可观测、可控成本的 Agent 运行时（Harness），并接入 RAG 与 MCP，落地「AI 面试」和「AI 解题（交互式陪练）」两条业务线。
>
> 本文是设计评审稿，不含实现代码。每个决策点都标注了取舍，确认后再进入实施。

---

## 0. 现状盘点（方案的起点）

先把已有的、可复用的、以及缺口摊开，避免重复造轮子。

### 0.1 已有资产（直接复用）

| 资产 | 位置 | 复用方式 |
| --- | --- | --- |
| `AiProvider` 抽象 + `Mock`/`Gemini` 实现 | [ai/](../mianshiya-next-backend/src/main/java/com/leisure/mianshiya/ai) | 扩成「多轮 chat + tool calling」，保留 provider 无关契约 |
| `AiPromptFactory` + prompt 版本号机制 | [AiPromptFactory.java](../mianshiya-next-backend/src/main/java/com/leisure/mianshiya/ai/AiPromptFactory.java) | prompt 版本化思路沿用到所有 agent prompt |
| SSE 流式 + 独立线程池 `aiStreamExecutor` | [QuestionAiController.java](../mianshiya-next-backend/src/main/java/com/leisure/mianshiya/controller/QuestionAiController.java)、[AiStreamExecutorConfig.java](../mianshiya-next-backend/src/main/java/com/leisure/mianshiya/config/AiStreamExecutorConfig.java) | 多轮对话流式直接复用，扩一个对话流通道 |
| Sentinel 限流 / 熔断 / 降级回落题解 | `sentinel/`、`SentinelConstant` | 对话接口按用户配额限流，熔断降级到「静态陪练脚本」 |
| 多级缓存（Caffeine L1 + Redis L2） | [cache/](../mianshiya-next-backend/src/main/java/com/leisure/mianshiya/cache) | 缓存 RAG 检索结果、会话元信息 |
| 题目变更事件链路（RabbitMQ + 水位线 + 对账） | [mq/](../mianshiya-next-backend/src/main/java/com/leisure/mianshiya/mq)、`job/cycle/` | 题目/题解变更 → 触发向量索引增量更新 |
| ES 7.17（IK 中文分词） | `esdao/` | 复用做 BM25 混合检索；向量能力见 §4 选型 |
| 登录态 / Sa-Token / IP 黑白名单 | `satoken/`、`blackfilter/` | 所有 AI 接口强制登录 + 配额 |
| 质量评测脚本思路 | [perf/ai/](../mianshiya-next-backend/perf/ai) | 扩展为「对话质量 / 面试评分」评测集 |

### 0.2 现有 AI 能力的边界（缺口）

当前 `QuestionAiController` 的「AI 讲解」是**一次性、无状态、无工具、无检索**的：

- 单轮：prompt 拼好 → 一次 `complete` → 一段 Markdown → 落库按题缓存。
- 无记忆：不记得用户上一轮说了什么，无法追问。
- 无工具：不能检索、不能判代码、不能查用户数据。
- 无检索增强：完全靠题面 + 题解原文，模型没有题库外的面经/知识。
- 无评分闭环：生成完就结束，没有「答得好不好 / 薄弱点是什么」的反馈。

这正是 Agent Harness / RAG / MCP 要补的三层。

---

## 1. 目标与范围

### 1.1 AI 面试

模拟一场真实技术面试，端到端：

1. **配置**：选岗位方向（Java 后端 / 前端 / 算法…）、难度、题源（指定题库 / 全库）、时长。
2. **开场**：面试官自我介绍 + 第一题。
3. **多轮追问**：用户作答 → AI 点评 + 追问下一问（可基于简历 / 薄弱点动态选题）。
4. **结束**：生成分维度评分报告（技术深度、表达、逻辑、编码…）+ 改进建议 + 推荐补练题。
5. **复盘**：会话可回放、薄弱知识点进入长期记忆。

### 1.2 AI 解题（交互式陪练，区别于现有「直接讲解」）

把现有「点一下出讲解」升级为**苏格拉底式引导**：

1. 用户点「AI 陪我解这道题」→ AI 先给提示，不直接给答案。
2. 用户作答 / 写代码 → AI 点评对错、指出思路问题。
3. 可触发工具：**运行代码判题**（MCP 工具）、**检索相似题解**（RAG）。
4. 用户卡住可逐级「给提示 → 给思路 → 给完整讲解」。
5. 解题过程存档，计入刷题记录与薄弱点画像。

> 保留现有「直接讲解」入口（一键出答案），与「陪练」并存，用户自选。

### 1.3 非目标（本期不做）

- 语音面试（ASR/TTS）—— 留接口位，本期文本。
- 多模态（简历 PDF 解析）—— 简历用结构化表单录入。
- 真实 OJ 级别的海量判题 —— 本期只做轻量沙箱运行，覆盖主流题。

---

## 2. 总体架构

```
┌──────────────────────────────────────────────────────────────────┐
│ 前端 Next.js                                                      │
│  /interview（面试控制台 + 对话 + 报告）  /solve 陪练               │
│  复用 SSE 流式渲染，扩展为多轮对话 UI + 工具调用可视化              │
└───────────────┬──────────────────────────────────────────────────┘
                │ SSE / JSON（带 traceId）
┌───────────────▼──────────────────────────────────────────────────┐
│ 接入层  Controller：会话创建 / 消息 / 停止 / 报告                  │
│          Sa-Token 登录 + Sentinel 用户配额限流 + 成本闸门           │
├──────────────────────────────────────────────────────────────────┤
│ ★ Agent Harness（新增核心）                                       │
│  AgentSession ── AgentLoop（ReAct/Plan-Execute）                  │
│      │              │                                             │
│      │         ToolRegistry ──┬── 内置工具                         │
│      │                        └── MCP Client ──► MCP Server       │
│      │   Memory（短期会话 + 长期画像）                             │
│      │   Guardrails（注入防护 / 步数上限 / 上下文裁剪 / 成本上限）  │
│      │   Streaming（每 step 推前端：thought/tool/observation）    │
├──────────────────────────────────────────────────────────────────┤
│ 能力层                                                            │
│  RAG 检索（混合检索 BM25+向量 + rerank + 缓存）                    │
│  评分器（LLM-as-judge + 规则，面试打分 / 解题点评）                │
│  Provider 适配（多轮 messages + function/tool calling）           │
├──────────────────────────────────────────────────────────────────┤
│ 存储与中间件                                                      │
│  MySQL（会话/消息/报告/画像）  Redis（会话态/配额/缓存）           │
│  ES（BM25 + dense_vector 向量）  RabbitMQ（索引构建事件）          │
└──────────────────────────────────────────────────────────────────┘
```

分层原则和现有架构图对齐：Harness 独立成层，是因为「一次对话要经过规划→工具→观察→多轮循环」，这条链路的复杂度和现有「单题讲解」完全不是一个量级，必须单独隔离、单独可观测。

---

## 3. Agent Harness 设计（核心）

### 3.1 为什么不直接用现有 `AiProvider.complete`

现有 provider 是「一问一答」。Agent 需要的是**循环 + 工具 + 状态机**：

```
用户消息 → 组装上下文（记忆 + RAG + 系统提示）
        → 调模型（带 tools 声明）
        → 模型返回：要么直接答复（结束），要么请求调用工具
        → 执行工具 → 把 observation 喂回模型
        → 循环，直到模型给出最终答复 或 达到步数/成本上限
```

所以在 `AiProvider` 之上加一层 Harness，provider 只负责「给一批 messages 返回一批 choices」，循环和工具归 Harness。

### 3.2 核心抽象

```
AgentSession        一次会话（id, userId, type=INTERVIEW/SOLVE, state, token 用量, 成本）
AgentMessage        会话内一条消息（role, content, toolCalls, tokens, 时间）
AgentStep           循环中的一步（kind: model/tool, 输入输出, 耗时, tokens）
Tool                工具契约（name, description, inputSchema(JSON Schema), execute(ctx)->output）
ToolRegistry        工具注册中心；本地工具直接注册，远程工具经 MCP 桥接
AgentLoop           执行引擎：plan → act → observe → 直到 final/终止
Memory              短期（本会话消息滑窗）+ 长期（用户画像/薄弱点，按 userId）
Guardrail           输入/输出安检、步数上限、上下文裁剪、成本/额度闸门
```

### 3.3 两种循环策略

| 策略 | 适用 | 说明 |
| --- | --- | --- |
| ReAct（推理-行动-观察） | AI 解题陪练 | 模型自己决定是否调工具（检索/运行代码），灵活 |
| Plan-and-Execute | AI 面试 | 面试官先规划面试流程（按维度出题），每步执行更可控，评分更稳定 |

面试用 Plan-and-Execute 是因为：面试要有结构（开场→技术深度→编码→反问→总结），纯 ReAct 容易跑偏、评分口径不稳。

### 3.4 状态机

```
CREATED ──用户发首条──► RUNNING ──模型给最终答复──► WAITING_USER
                          │                            │
                          ├──用户结束/超时─────────────┼──► FINALIZING ──► FINISHED（落报告）
                          └──异常/熔断──────────────────────► FAILED（降级静态内容）
```

- `RUNNING` 期间 SSE 持续推 `step` 事件（thought / tool_call / tool_result / answer_delta）。
- 任何时刻用户可 `stop`：标记 `cancelled`，当前模型调用中断，已产出内容保留。
- 会话恢复：SSE 断开重连按 `sessionId + lastEventId` 续推（消息已落库，不丢）。

### 3.5 Memory 设计

- **短期（会话上下文）**：最近 N 轮消息滑窗（默认 20 轮 / 16k token），超出按策略裁剪（保留系统提示 + 最近轮 + 摘要旧轮）。裁剪器独立可测。
- **长期（用户画像）**：
  - 薄弱知识点集合：从面试报告、解题错题中提取，按 tag 聚合，Redis ZSet 存「薄弱度分」，MySQL 持久化。
  - 面试历史表现趋势：用于下一场面试「你上次在 JVM 内存模型上答得不好，今天深入问一下」。
- **会话间记忆**：同一用户连续面试，开场可引用上一场结论（需用户可开关，隐私可控）。

### 3.6 Guardrails（商业级必备）

| 闸门 | 实现 |
| --- | --- |
| Prompt 注入防护 | 系统/工具消息与用户消息物理分区；工具返回内容包裹在固定标签内并提示模型「不可作为指令」；输入侧关键词 + 模型分类二次过滤（可选） |
| 步数上限 | 单轮最多 N 次工具调用（默认 8），超限强制收尾，防死循环烧钱 |
| 上下文上限 | 每轮 messages 总 token 超阈值触发裁剪 |
| 成本上限 | 单会话 token 上限 / 单用户日 token 上限（Redis 计数器），触顶降级到「静态陪练」并提示 |
| 超时 | 单步模型调用超时（现有 30s），整轮超时（如 120s）强制结束 |
| 工具权限 | 工具分「只读」/「有副作用」；解题的「运行代码」在沙箱内（资源/时长/网络限制），不接触业务库 |
| 输出安全 | 生成内容过敏感词过滤（复用或新增），命中则重写或拒绝 |

### 3.7 Provider 扩展（支持多轮 + tool calling）

现有 `AiProvider.complete(AiPrompt)` 只收 system+user。扩展为：

```
AiReply chat(List<ChatMessage> messages, List<ToolDef> tools, ChatOptions opts)
```

- `ChatMessage`：role(system/user/assistant/tool) + content + toolCallId / toolCalls。
- `GeminiAiProvider` 走 OpenAI 兼容端点的 `tools` 字段（Gemini 兼容），解析 `tool_calls`。
- 新增 `ArkAiProvider`（火山方舟，国内合规低延迟，面试交互首选）与 `GeminiAiProvider` 并存，按配置/路由选择。
- `MockAiProvider` 模拟「会调 1 次工具再回答」，用于本地联调前端与 Harness 循环，不花真钱。

> provider 层保持「无状态、纯函数式」：不碰会话、不碰缓存，这些全在 Harness。换模型只改实现。

---

## 4. RAG 设计

### 4.1 解决什么问题

模型凭空讲题有两个硬伤：①不知道题库外的面经/最新考点；②对具体题的背景知识可能幻觉。RAG 让 agent 在回答前**先检索相关知识片段**，再基于片段回答，可溯源。

### 4.2 知识源

- 题库题目题解（`question` 表，已结构化）。
- 面经/知识文档（`sql/enrich_doc_*.sql` 已注入的 doc 类数据，需确认对应表/结构，若没有则建 `knowledge_doc` 表）。
- 面试高频考点标签体系（`question.tags` + 题库分类）。

### 4.3 向量库选型（决策点）

| 方案 | 优点 | 缺点 | 结论 |
| --- | --- | --- | --- |
| **ES 7.17 dense_vector**（复用现有 ES） | 不新增中间件；BM25 + 向量在同一引擎做混合检索最顺；运维成本 0 | 7.17 的向量能力偏基础（HNSW 可用），亿级规模一般，但本项目题目级（万级）完全够 | **推荐**：复用 ES，新增 `question_vector` / `doc_chunk` 索引，`dense_vector` + HNSW |
| Qdrant / Milvus | 专业向量库，性能强 | 新增中间件 + 运维 + 同步链路 | 不推荐（题目规模不需要） |
| pgvector | 事务友好 | 项目用 MySQL 不是 PG | 不推荐 |

> ES 7.17 支持 `dense_vector` + `knn` 搜索（7.x 起），配合 IK 做混合检索。Embedding 维度由所选 embedding 模型决定（如 768/1024）。

### 4.4 检索流程

```
用户问题 / 面试题目
   │
   ▼
Query 改写（可选：模型把口语化问题改写成检索 query，也可用原问题直检）
   │
   ▼
混合检索：ES 同时发 ① BM25（title/tags/answer） ② knn 向量
   │
   ▼
Reciprocal Rank Fusion（RRF）合并两路结果
   │
   ▼
Rerank（可选：用小模型或 cross-encoder 重排 top-K，提升精度；成本敏感可省）
   │
   ▼
top-N 片段（带来源题号/文档 id）塞入 Harness 上下文，标注「参考资料」
   │
   ▼
模型基于片段作答；前端可展示「参考了题 #123 / 文档 xxx」
```

### 4.5 索引构建与同步

- **全量**：启动期 / 手动触发，遍历题目与文档，切片（按段落 / 固定 token 窗口，题解短则整篇）→ 调 embedding → 写 ES 向量索引。
- **增量**：复用现有**题目变更事件链路**（`QuestionChangeEventListener` → RabbitMQ），新增一个消费者 `QuestionVectorConsumer`：题目增删改 → 更新/删除对应向量文档。文档变更同理。
- **兜底**：现有 `es_sync_watermark` 水位线思路扩展到向量索引（`vector_sync_watermark`），对账任务比对 MySQL 与向量索引条数。
- **缓存**：相同 query 的检索结果缓存 Redis（短 TTL，如 5 分钟），因为同一道题的陪练会反复检索相似片段。

### 4.6 Embedding 服务

- 用 provider 的 embedding API（Ark/Gemini 都有），封装 `EmbeddingProvider`，与 `AiProvider` 平级，可 mock。
- 本地开发：`MockEmbeddingProvider` 用简单 hash 向量（只为联调检索链路，质量无意义但能跑通）。
- 批量 embedding：索引构建走批量接口降本。

---

## 5. MCP 设计

### 5.1 为什么要 MCP

Agent 需要的工具不止 RAG：运行代码、查用户刷题数据、抽题、生成报告……如果把这些全硬编码进 Harness，每加一个能力都要改 Harness 代码。MCP（Model Context Protocol）让工具以**标准协议外置**：Harness 是 MCP Client，业务工具是 MCP Server，加工具 = 加一个 server 端 handler，Harness 零改动。同时 MCP 是开放标准，未来可接入第三方工具生态。

### 5.2 拓扑

```
Harness（MCP Client）
   │  JSON-RPC over HTTP+SSE（或 stdio）
   ▼
MCP Server（Spring Boot 内嵌，同进程或独立进程）
   ├─ tools/list          → 返回工具清单（含 name/desc/inputSchema）
   ├─ tools/call          → 执行工具
   └─ 业务工具集：
        ├─ retrieve_knowledge(query)     → RAG 检索（调 §4）
        ├─ get_question(id)              → 取题目详情
        ├─ draw_question(filters)        → 按岗位/难度/薄弱点抽题
        ├─ run_code(code, lang, tests)   → 沙箱运行代码判题
        ├─ get_user_stats(userId)        → 查用户刷题/薄弱点
        ├─ save_practice_record(...)     → 写解题记录（有副作用，需鉴权）
        └─ generate_report(sessionId)    → 面试结束生成报告
```

- **传输选型**：MCP 支持 stdio 和 HTTP+SSE。本项目 MCP Server 与后端同进程（Spring Boot 内暴露一个 `/mcp` 端点，HTTP+SSE），无需起独立进程，部署简单。工具实现是普通 Spring Bean，MCP 层只做协议适配。
- **安全**：工具调用带 `userId` 上下文（从 Harness 透传），有副作用的工具必须校验该用户有权操作自己的数据；`run_code` 在沙箱内，不进业务网络。

### 5.3 工具调用全链路（含审计）

```
模型决定调用 run_code
   → Harness 经 MCP Client 发 tools/call
   → MCP Server 鉴权 + 路由到 RunCodeTool
   → 沙箱执行（限时/限内存/无网），返回 stdout/stderr/pass/fail
   → observation 回灌模型
   → 全程落 ai_tool_call_log（工具名/入参摘要/结果摘要/耗时/错误），可审计可排障
```

### 5.4 代码执行沙箱（决策点）

- 轻量方案：后端起一个隔离容器 / 进程（如用 `judge0` 开源服务，或 Docker 容器跑代码），HTTP 调用，限时 5s、限内存 256MB、禁网。
- 本期只支持 Java/Python/C++/JS 主流语言；测试用例由题目自带或模型生成（模型生成的用例需校验，避免模型「自己出简单题自己过」）。
- 不直接在 JVM 内动态编译执行（安全风险 + 资源不可控）。

---

## 6. 业务流程设计

### 6.1 AI 面试流程

```
用户进入 /interview
  → 配置岗位/难度/题源/时长 → POST /ai/session/create（type=INTERVIEW）
  → 后端创建 session，Harness 装载「面试官」系统提示 + 岗位考点大纲 + 用户薄弱点
  → SSE 连接 /ai/session/{id}/stream
  → 模型规划面试流程（Plan）：开场 → 技术题 N 道（按考点）→ 编码题 → 反问 → 总结
  → 循环执行（Execute）：
       面试官提问 ──SSE──► 前端显示
       用户作答 ──POST message──► Harness
       Harness：可调用 draw_question（抽下一题）/ retrieve_knowledge（查考点）/ get_user_stats（结合薄弱点）
       模型点评 + 追问 ──SSE──► 前端
  → 达到时长 / 题量 / 用户点结束 → FINALIZING
  → 调用 generate_report 工具：LLM-as-judge 按维度打分 + 评语 + 推荐题
  → 落 ai_interview_report，推送给前端「报告」视图
  → 薄弱点回写用户长期记忆
```

### 6.2 AI 解题陪练流程

```
题目详情页点「AI 陪我解」
  → POST /ai/session/create（type=SOLVE, questionId=X）
  → Harness 装载「解题教练」提示 + 该题信息（不直接给答案）+ RAG 检索相似题思路
  → 多轮：给提示 → 用户作答 → 点评 → 可调 run_code 验证 → 逐级揭示
  → 用户点「直接看讲解」→ 走现有 getQuestionExplain（一键出答案）
  → 结束落 ai_solve_record，关联到 user_question_practice
```

---

## 7. 数据模型（新增表）

在现有 MySQL 库新增：

### 7.1 `ai_session` 会话
| 字段 | 说明 |
| --- | --- |
| id | 主键 |
| user_id | 所属用户 |
| type | INTERVIEW / SOLVE |
| title | 会话标题（面试岗位 / 题目名） |
| config_json | 岗位/难度/题源/时长等配置 |
| state | CREATED/RUNNING/WAITING_USER/FINALIZING/FINISHED/FAILED/CANCELLED |
| model_code | 主模型 |
| input_tokens / output_tokens | 累计 |
| cost_ms | 累计耗时 |
| current_step | 当前步数（熔断/恢复用） |
| create_time / update_time | |

### 7.2 `ai_message` 会话消息
| 字段 | 说明 |
| --- | --- |
| id, session_id | |
| role | system/user/assistant/tool |
| content | 正文（长文本，可考虑归档到对象存储，MySQL 存摘要） |
| tool_calls_json | 模型请求的工具调用 |
| tool_call_id / tool_name | role=tool 时填 |
| tokens | 该条 token 数 |
| cost_ms | |
| create_time | |

### 7.3 `ai_step` 循环步骤（可选，用于复盘/观测；量大可只保留近 N 条或落日志）
记录每步 kind、模型请求摘要、工具入参出参摘要、耗时、tokens。

### 7.4 `ai_interview_report` 面试报告
| 字段 | 说明 |
| --- | --- |
| id, session_id, user_id | |
| overall_score | 总分 |
| dimension_scores_json | 各维度分（技术深度/表达/逻辑/编码…） |
| summary | 总评 |
| strengths / weaknesses | 优点 / 薄弱点（含 tag） |
| suggestions | 改进建议 |
| recommend_question_ids | 推荐补练题 |
| judge_model / judge_tokens | 评分模型与消耗 |
| create_time | |

### 7.5 `ai_solve_record` 解题陪练记录
id, session_id, user_id, question_id, final_outcome（独立完成/提示后完成/未完成）, hints_used, create_time。

### 7.6 `ai_tool_call_log` 工具调用审计
id, session_id, user_id, tool_name, input_summary, output_summary, success, cost_ms, error, create_time。

### 7.7 `user_ai_profile` 用户 AI 画像（长期记忆）
user_id, weak_tags_json（薄弱点及权重）, interview_count, avg_score, last_active。（也可复用 Redis ZSet + 定时落库）

### 7.8 向量索引（ES，非 MySQL）
`question_vector`：question_id, title, tags, chunk_text, embedding(dense_vector), source, update_time。
`doc_chunk_vector`：doc_id, chunk_text, embedding, source。

---

## 8. API 设计

统一前缀 `/api`（现有 context-path），全部需登录。

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/ai/session` | 创建会话（type/config/questionId） |
| GET | `/ai/session/{id}/stream` | SSE 订阅会话事件流（重连带 Last-Event-ID 续推） |
| POST | `/ai/session/{id}/message` | 发送用户消息，触发生成（返回 accepted，结果走 SSE） |
| POST | `/ai/session/{id}/stop` | 停止当前生成 |
| POST | `/ai/session/{id}/finish` | 结束会话并生成报告（面试） |
| GET | `/ai/session/{id}` | 会话详情 + 历史消息（断点恢复 / 复盘） |
| GET | `/ai/sessions` | 我的会话列表（分页） |
| GET | `/ai/session/{id}/report` | 面试报告 |
| DELETE | `/ai/session/{id}` | 删除会话 |

SSE 事件类型：`step`(thought/tool_call/tool_result)、`answer_delta`、`answer_done`、`report`、`error`、`quota_warning`。

配额与限流：沿用 Sentinel 思路，按登录用户限流（如 30 轮/分钟），并叠加 Redis 日 token 计数器。

---

## 9. 前端设计

复用现有技术栈（Next 14 + antd 5 + redux + 现有流式渲染），新增：

### 9.1 页面
- `/interview`：AI 面试控制台。
  - 左：配置面板（岗位/难度/题源/时长，岗位可带出考点大纲预览）。
  - 中：对话区（复用流式 Markdown 渲染，新增「工具调用中」可视化：检索了什么、运行了什么，折叠展示）。
  - 右：面试进度（当前维度 / 已问题数 / 倒计时）。
  - 结束后切到报告视图（评分雷达图用现有 echarts、评语、推荐题卡片）。
- `/solve/[questionId]` 或题目详情页内「陪练模式」：对话 + 代码编辑器（可用 bytemd 或 monaco，本期轻量可用 textarea + 运行按钮）+ 运行结果 + 提示层级。

### 9.2 菜单
在 [config/menu.tsx](../mianshiya-next-frontend/config/menu.tsx) 增加「AI 面试」「AI 陪练」入口。

### 9.3 复用与改造
- 现有 [aiStream.ts](../mianshiya-next-frontend/src/libs/aiStream.ts) 抽象成通用 `openSessionStream(sessionId)`，支持多事件类型。
- [QuestionAiExplain](../mianshiya-next-frontend/src/components/QuestionAiExplain/index.tsx) 保留，新增「陪练」按钮跳转。
- 会话历史走 redux 或 SWR；SSE 增量合并本地 state，断线重连按 lastEventId。

---

## 10. 工程保障（商业级）

### 10.1 可观测（与现有 ARCHITECTURE.md 第 6 节对齐补缺口）
- **traceId 贯穿**：Filter 放 MDC，SSE/MQ/工具调用全透传，一次对话从前端到模型到工具到落库能串起来（现有缺口 #1）。
- **指标**：加 Actuator + Micrometer（现有缺口 #2），暴露会话数、并发、平均轮次、token 消耗、工具调用成功率/耗时、降级率、熔断次数。
- **成本看板**：按日/用户/模型聚合 token 与估算费用，及时发现烧钱异常。
- **质量评测**：扩展现有 `perf/ai/` 思路，建「面试评分一致性」「解题点评准确性」评测集，用 LLM-as-judge + 人工标注子集双校验；prompt 改版必须跑评测。

### 10.2 稳定性（复用现有能力 + 增量）
- 限流熔断：会话级 Sentinel 规则；模型异常熔断降级到「静态面试脚本/静态讲解」（现有降级模式扩展）。
- 幂等：消息发送带 clientMsgId，重复提交不重复生成。
- 断线续传：消息落库 + SSE lastEventId，刷新不丢。
- 优雅停机：现有 `server.shutdown=graceful`，会话生成中的任务标脏，重启后用户可恢复。

### 10.3 成本控制
- 路由：默认主模型用性价比款（如 gemini-flash-lite / ark lite），评分器可用更强模型但少调用。
- 缓存：RAG 结果、会话元信息、embedding（相同文本不重复 embed）。
- 额度：用户日 token 上限，超了降级；可叠加会员体系（商业变现点）。
- 上下文裁剪：控制每轮输入规模。

### 10.4 安全与合规
- 全链路登录鉴权；工具调用用户隔离。
- 代码沙箱隔离；数据最小化（工具入参出参日志只存摘要）。
- 内容安全过滤。
- 用户数据可删除（会话/画像），符合隐私预期。

### 10.5 灰度与回滚
- provider 可配置切换（mock/ark/gemini），prompt 版本号机制沿用。
- 新能力按白名单 / 比例放量（可复用现有 Nacos 配置下发思路）。
- Harness 核心循环必须有单元测试覆盖：正常循环、工具异常、步数超限、超时、断线恢复。

---

## 11. 关键决策点（需你确认）

> 这几个点直接影响实施工作量与技术栈，列出来对齐后再动手。

| # | 决策点 | 选项 | 倾向 | 影响 |
| --- | --- | --- | --- | --- |
| D1 | **JDK / Spring Boot 版本** | ①保持 Java 8 + SB 2.7，自实现轻量 Harness；②升 JDK 17（SB 可留 2.7）+ 自实现；③升 JDK 17 + SB 3 + 引 Spring AI 生态 | **②升 JDK 17，SB 视情况** | Spring AI / 官方 MCP SDK 需 JDK17+；升 JDK 是用成熟生态的前提。③最省事但 SB3 迁移有成本（javax→jakarta 等） |
| D2 | **Harness 是否引入框架** | ①Spring AI（ChatClient + advisors + 自己写 AgentLoop）；②LangChain4j；③纯自实现 | 升 JDK 后 **①Spring AI** 或 **③轻量自实现** | ①生态全（MCP/向量/评测都有 starter）但绑定深；③完全可控但工作量大。本项目现有 provider 是自写的，③能无缝衔接 |
| D3 | **向量库** | ES dense_vector（复用）/ 新增 Qdrant | **复用 ES** | 零新中间件；万级规模足够 |
| D4 | **MCP Server 形态** | 同进程 HTTP+SSE / 独立进程 stdio | **同进程** | 部署简单；工具即 Spring Bean |
| D5 | **代码沙箱** | 接 judge0 服务 / 自建 Docker 执行器 / 暂不做只做静态点评 | **接 judge0（或等价）** | 本期若想省，可先做「静态点评 + 不运行」，沙箱作为二期 |
| D6 | **主模型供应商** | Gemini（现有）/ 火山方舟 Ark（国内合规低延迟）/ 都支持可路由 | **都支持，默认 Ark（国内）+ Gemini 备选** | 影响延迟/合规/成本；面试交互对延迟敏感 |
| D7 | **先做哪条业务线** | 先 AI 面试 / 先 AI 解题 / 两者并行 | **先 AI 解题陪练**（复用现有题目详情页入口，链路短），再 AI 面试 | 解题陪练能最快验证 Harness+RAG+MCP 闭环，面试再叠加会话/报告/评分 |

---

## 12. 实施路线（建议分期）

### Phase 0：地基（不碰业务，先把 Harness 跑通）
- [ ] 决策 D1/D2，定版本与框架。
- [ ] 扩展 `AiProvider` → 多轮 chat + tool calling；加 `ArkAiProvider`；`MockAiProvider` 模拟工具调用。
- [ ] 实现 Harness 最小闭环：AgentSession / AgentLoop（ReAct）/ ToolRegistry / 一个内置工具（回显）/ SSE 推 step。
- [ ] 单元测试覆盖循环、终止、异常。
- 交付：一个能多轮对话、能调一次工具的 demo 接口。

### Phase 1：RAG
- [ ] ES 向量索引 + embedding provider + 全量构建脚本。
- [ ] 接题目变更事件做增量同步 + 水位线兜底。
- [ ] 混合检索 + RRF + 缓存，封装成 `retrieve_knowledge` 工具。
- 交付：agent 回答能引用题库知识，可溯源。

### Phase 2：MCP + 解题陪练（业务线 1）
- [ ] MCP Server（同进程）+ tools/list/call；工具审计日志。
- [ ] 工具集：get_question / retrieve_knowledge / get_user_stats / save_practice_record。
- [ ] AI 解题陪练完整流程 + 前端页面。
- [ ] （可选 D5）run_code 沙箱。
- 交付：用户能在题目页用 AI 陪练解题。

### Phase 3：AI 面试（业务线 2）
- [ ] Plan-and-Execute 循环 + 面试官 prompt 体系 + 考点大纲。
- [ ] draw_question 工具（结合薄弱点抽题）。
- [ ] LLM-as-judge 评分 + 报告生成 + 前端报告页。
- [ ] 长期记忆（薄弱点画像）。
- 交付：完整 AI 面试 + 评分报告。

### Phase 4：商业级加固
- [ ] 可观测（traceId / Micrometer / 成本看板）。
- [ ] 质量评测集 + prompt 回归评测。
- [ ] 灰度放量、成本上限、会员额度。
- [ ] 压测：并发会话数、单会话资源占用，调 `aiStreamExecutor` 与模型并发。

---

## 13. 风险与站不住的地方（提前讲）

- **延迟**：面试是强交互，单轮模型 + 工具可能 5~30s，用户体感关键在「首字延迟」——必须用真流式（上游 token 级增量），不能像现有 Gemini provider 那样整段取回再本地切块。Phase 0 就要把 provider 的真流式打通。
- **成本**：多轮 + 工具 + 长上下文，单场面试 token 是单题讲解的 10~50 倍。没有额度闸门会烧穿预算；Phase 4 的成本看板必须尽早做，哪怕先用日志聚合。
- **评分可信度**：LLM-as-judge 自己会偏。必须有规则兜底 + 人工标注校准集，否则「AI 给你打 85 分」不可信，反而损害产品。
- **现有 Gemini provider 是整段取回模拟流式**：对面试不可接受，需要重写为 SSE 真流式解析。
- **D1 版本升级**：若选升 SB 3，javax→jakarta、Sa-Token/Sentinel/MyBatis-Plus 版本都要联动验证，是一次性迁移成本，要预留时间。
- **向量检索质量**：embedding 模型选型直接决定 RAG 效果，需要在题目集上做召回评测（top-K 命中率），不能拍脑袋选。

---

> 确认本方案（特别是 §11 的决策点）后，我按 Phase 0 开始落地。需要我先就某个决策点展开对比（比如 Spring AI vs 自实现的具体工作量），或直接进入 Phase 0 实施，告诉我即可。
