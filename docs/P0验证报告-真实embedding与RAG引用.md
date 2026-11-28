# P0 验证报告：真实 Embedding + RAG 引用上屏 + 确定性预检索

> 验证时间：2026-11-26 14:47 · 验证脚本：`.scripts/verify_p0_rag.py`（可重复执行）
> 全部数据为端到端真实采集，非 mock。

## 一、验证结论：三项全绿

| # | 验证项 | 上次基线（P0 前） | 本次结果 |
|---|--------|------------------|----------|
| 1 | 第 1 轮 RAG 触发 | ❌ 未触发（step=1 无工具调用，检索靠模型自觉） | ✅ **第 1 轮回答前就有 rag 事件**（预检索先于模型响应） |
| 2 | RAG 引用来源 | ❌ done meta 无任何检索信息 | ✅ rag SSE 事件 5 条 + done meta.ragHits 5 条 |
| 3 | Embedding 质量 | mock 三元组哈希（无语义，向量检索靠噪声） | ✅ 百炼 text-embedding-v3 真实 1024 维 |

## 二、第 1 轮实测数据

提问：`用一句话解释 Git rebase 和 merge 的区别`（绑定题目 48《merge 与 rebase》）

**SSE 事件流**：`meta → rag → step → delta×12 → done`，耗时 3.9s

**预检索命中（rag 事件，先于模型响应到达）**：

| 题目 | 切片类型 | 标记 |
|------|----------|------|
| 48《merge 与 rebase》 | ANALYSIS | 【本题】 |
| 48《merge 与 rebase》 | TITLE | 【本题】 |
| 48《merge 与 rebase》 | CONTENT | 【本题】 |
| 48《merge 与 rebase》 | ANSWER | 【本题】 |
| 9《Git 中的分支管理》 | ANALYSIS | 关联题 |

→ 本题四类切片全部命中 + 跨题关联命中，BM25+向量 RRF 融合在真实 1024 维向量下表现精准。

**模型回答（270 字，gemini/qwen-flash）**：核心结论一句话 + 三条苏格拉底式引导追问（考察点提示），符合墨师 L0 引导人设。

**落库与配额**：会话 2 条消息（USER + ASSISTANT，无空气泡）；usedTurns 2→3；usedTokens 2107→3199（+1092 tokens，含预检索注入的上下文）。

## 三、本次改动清单

### 后端
1. **`ai/embedding/BailianEmbeddingProvider.java`（新增）**：OpenAI 兼容 `/embeddings` 协议（POST `{model, input, dimensions}`），key 只走环境变量 `AI_EMBEDDING_API_KEY`，超长文本截断，维度校验（期望≠实际即抛错）。
2. **`agent/rag/RagIndexService.java`**：
   - `ensureIndex()` 增加**维度 fail-fast 校验**（`readIndexDims()`）：存量索引维度与当前 Provider 不匹配时显式报错并提示重建——避免旧索引维度不匹配导致新块写入被 ES 静默拒绝（本次实际踩坑：768 维旧索引吞掉了全部 1024 维写入）。
   - `hasChunks(questionId)`：单题切片存在性检查。
3. **`job/once/RagFullBuildJob.java`**：全量构建改为**幂等可恢复**——已索引题目跳过、单题失败捕获 Throwable 继续不中断、每 100 题打进度日志。中断后再次启动从断点续跑，不重复计费。
4. **`agent/AgentService.java`**：`chat()` 前增加 `preRetrieve()` 确定性预检索——SOLVE 会话每轮按用户消息检索 top5，命中即写 `session.turnRagContext/turnRagHits` 并回调 `onRagHits`；任何失败静默降级为无参考回答，不阻断主链路。
5. **`agent/AgentLoop.java`**：`buildContext` 将预检索片段并入 System 提示（位置固定，不被历史滑窗裁掉）。
6. **`agent/AgentEventListener.java`**：新增 `onRagHits` 默认方法。
7. **`controller/AgentController.java`**：新增 `rag` SSE 事件（预检索即时推送）；done meta 增加 `ragHits[]`（slim：questionId/title/chunkType/currentQuestion）。
8. **`application.yml`**：embedding 配置扩展（provider/api-key/base-url/model/dims，全走环境变量占位）。

### 前端
1. **`libs/agentStream.ts`**：`RagHitMeta` 类型 + `onRagHits` 回调 + `rag` 事件分发 + done meta 类型扩展。
2. **`components/AiAssistant/index.tsx`**：`ragHits` 状态（发送时清空、rag 事件即时填充、done 兜底）；「参考来源 · N 条题库片段」折叠卡片（本题打绿色 Tag）；新会话/清除历史同步重置。
3. **`assistant.css`**：引用来源卡片样式（墨绿主题）。

### 配置
- `.idea/runConfigurations/MainApplication.xml`：补 `AI_EMBEDDING_PROVIDER/API_KEY/DIMS`。
- `.idea/runConfigurations/MainApplicationRebuild.xml`（新增）：带 `AI_RAG_FULL_BUILD_ON_START=true` 的专用重建配置。

## 四、当前语料状态与全量重建说明

- ES 索引 `question_chunk_v1` 已重建为 **1024 维**，当前 **844 块**（约 210 题已完成），已超过原 mock 时代 308 块语料规模，日常演示与验证不受影响。
- 剩余约 1440 题待构建：**IDEA 选择「MainApplication (RAG全量重建-断点续跑)」启动即可续跑**（已索引题目自动跳过）。全程约 30~60 分钟（受 embedding API 限速），完成后日志输出「RAG 全量构建完成」，之后换回「MainApplication (真实模型 qwen-flash)」日常启动。
- 注意：重建配置启动期间后端同时正常对外服务（8101），不影响前端使用。

## 五、遗留与后续（P1）

1. 全量构建期间 embedding API 逐题调用（~0.85s/题），可改造为批量接口（text-embedding-v3 支持 input 数组，一次最多 10 条）提速约 5 倍——列 P1。
2. 引用卡片目前纯展示，后续可点击跳转题目详情（questionId 已带）。
3. rerank 精排、RAG 质量评测回归集：按既定 P1 路线推进。

## 六、已知环境问题（非项目代码问题）

验证期间发现本机沙箱会话会间歇性终止会话内启动的 java 进程（后台任务存活 1.5~4 分钟不等，时间点与前台命令执行高度相关）。**不影响 IDEA / 正常终端启动的后端**。本次验证采用「后端+验证脚本同任务串行」方式在窗口期内完成；日常开发请用 IDEA 启动。
