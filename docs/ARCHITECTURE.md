# 架构设计与技术实证

> 本文按「问题 → 方案 → 证据 → 边界」四步法展开，所有数字、表格、类名均来自代码与实测，可对应到 README 核心能力表的锚点。
> 架构图（PlantUML 源码在 `docs/architecture/` 同目录）只画已落地的实线框，灰底 `<<未落地>>` 明确标出缺口，面试追问时写上去的每个框都能指到具体类。

---

## 目录（供 README 跳转）

- [架构分层图](#架构分层图)
- [§3.1 AI 能力（RAG + Agent + 讲解评测）](#31-ai-能力rag--agent--讲解评测)
  - [RAG 混合检索](#rag-混合检索)
  - [Agent ReAct 循环](#agent-react-循环)
  - [AI 讲解可量化评测](#ai-讲解可量化评测)
- [§3.2 缓存（多级缓存）— 读路径优化](#32-缓存多级缓存--读路径优化)
  - [存储选型：BitMap 刷题打卡](#存储选型bitmap-刷题打卡)
- [§3.3 数据一致性 — 写路径同步](#33-数据一致性--写路径同步)
- [§3.4 安全与风控](#34-安全与风控)
  - [动态 IP 黑名单（布隆过滤器）](#动态-ip-黑名单-布隆过滤器)
  - [密码存储](#密码存储)
  - [AI Token 日配额](#ai-token-日配额)
- [§3.5 部署与 CI](#35-部署与-ci)
- [§3.6 可观测性](#36-可观测性)
  - [全链路 traceId](#全链路-traceid)
- [§4 已知限制 / 未落地项](#4-已知限制--未落地项)
- [§5 测试覆盖与 CI](#5-测试覆盖与-ci)
- [关键文件清单](#关键文件清单)

---

## 架构分层图

![运行时分层架构](architecture/architecture.png)

| 层 | 职责 | 关键类 / 配置 |
| --- | --- | --- |
| 1 接入层 | SSR 和浏览器位置不同、地址不同：Node 进程在服务器侧发请求，浏览器在用户机器上发请求，一个 baseURL 满足不了两种位置 | `mianshiya-next-frontend/src/libs/request.ts`，`API_BASE_URL`（运行时）/ `NEXT_PUBLIC_API_BASE_URL`（构建时内联） |
| 2 防护层 | 请求进业务逻辑之前的四道闸，越靠前的闸越便宜：先按 IP 挡掉，再谈鉴权和限流 | `blackfilter/BlackIpFilter`（`HIGHEST_PRECEDENCE`）、`utils/ClientIpResolver`、`blackfilter/IpBloomFilter` + `IpWhitelist`、`satoken/SaTokenConfigure` |
| 3 应用层 | 参数校验 + 埋点 + 编排，不含业务规则 | `controller/*`、`sentinel/SentinelRulesManager`、`aop/LogInterceptor` |
| 4 加速层 | 独立成层是因为它是读路径的全部瓶颈所在：一次题库详情不缓存要打 6 条 SQL | `cache/MultiLevelCache`、`cache/BankDetailCache`、`cache/MultiLevelCacheProperties` |
| 5 领域层 | 业务规则与降级策略 | `service/impl/QuestionServiceImpl`、`QuestionAiAnalysisServiceImpl`、`ai/*` |
| 6 存储与派生层 | MySQL 是唯一事实源；ES 是派生数据；Redis 只是加速层，丢了不影响正确性 | `application.yml` Druid、`esdao/QuestionEsDao`、`config/RabbitMqConfig` |
| 7 一致性链路 | 单列一层是因为三端一致是这个项目最容易被追问的地方 | `mq/QuestionChangeEventListener`、`mq/QuestionSyncConsumer`、`job/cycle/IncSyncQuestionToEs`、`job/cycle/QuestionReconciliationJob` |
| 8 观测面 | 横切层 | 已有：`aop/LogInterceptor`、Druid stat、`controller/CacheController`、Sentinel csp.log |

---

## §3.1 AI 能力（RAG + Agent + 讲解评测）

### RAG 混合检索

**问题**：纯 BM25 中文分词漏掉语义匹配，纯向量检索漏掉精确关键词，单链路容易出"有题搜不到"。

**方案**：题目按段落分块 → BM25 top20 + dense_vector top20 → 应用层 **RRF 融合**（倒数排名倒数和，k=60）→ top-K。可选**精排重排**（`rerank.enabled=true` 时对 RRF 候选做交叉编码精排）。任何一步失败都降级（向量失败走纯 BM25，全部失败返回空），RAG 故障不阻断对话。结果按 `query + excludeQuestionId + topK` 缓存 5 分钟。

**关键参数**（`application.yml` `mianshiya.ai.rag`）：`index-name=question_chunk_v1`、`dims=768`、`top-k=5`、`rrf-k=60`。Embedding provider 默认 mock（本地哈希，纯确定性跑通链路），`embedding.provider=bailian` 时接阿里云百炼 `text-embedding-v3`。

**证据**：自建 77 题回归集 + 端到端测试 `RrfMergeTest` 验证检索链路通；`QuestionChunkerTest` 钉死段落切分行为。

**边界**：Embedding 维度切换后需 `AI_RAG_FULL_BUILD_ON_START=true` 全量重建索引；三组检索基准（混合 / 纯 BM25 / 纯向量）的 hit_rate / MRR 尚未跑，当前仅有 77 题回归集端到端通链路证据。影响范围：混合检索相对纯 BM25 / 纯向量的真实增益无法量化。下一步：补三组基准（hit_rate / MRR），当前标注为待补。

**关键文件**：`agent/rag/RagRetrievalService.java`、`agent/rag/QuestionChunker.java`、`mq/QuestionRagSyncConsumer.java`（题目变更后同步更新 RAG 索引）

---

### Agent ReAct 循环

**问题**：单一 AI 讲解覆盖不了用户追问、代码运行、题库检索等复杂场景，需要能调工具的 Agent。

**方案**：`AgentLoop` 执行引擎（ReAct 循环）——用户消息入会话 → 模型返回工具调用 → Harness 执行工具 → 工具结果回灌成 tool 消息 → 循环继续 → 模型返回纯文本作为最终答复。终止条件：模型给最终答复 / 达到步数上限（默认 6 步）/ 执行异常。长会话超过 12 轮自动把滑窗外历史压成摘要固定放 System 位（`ContextSummarizer`），避免 token 无限增长。

**会话类型**：5 种会话形态各自装载独立系统提示与工具集——`INTERVIEW`（AI 面试 Plan-and-Execute）、`SOLVE`（解题陪练 ReAct + 检索/运行代码）、`PRACTICE`（专项带练）、`BANK`（墨师帮检索题库）、`CHAT`（通用 PoC）。会话存储可切 MySQL（默认）/ memory（本地调试）。

**工具集**：7 个业务工具——站内 4 个（`GetQuestionTool` 按 id 取题、`RetrieveKnowledgeTool` RAG 检索、`SavePracticeRecordTool` 落练习记录、`GetUserStatsTool` 读用户刷题统计）+ MCP 暴露 3 个（`ListQuestionBanksTool` / `GetQuestionBankTool` / `CreateQuestionBankTool`，外部 Agent 通过 JSON-RPC 2.0 over HTTP+SSE 接入，鉴权双轨：站内 Sa-Token cookie 或 `Authorization: Bearer <key>`）。另有 `EchoTool` 为 PoC 联调回显桩，`supportedTypes()` 返回空集，不暴露给任何业务会话，不计入业务工具集。

**关键文件**：`agent/AgentLoop.java`、`agent/AgentSession.java`、`agent/ToolRegistry.java`、`agent/ContextSummarizer.java`、`mcp/McpController.java`

---

### AI 讲解可量化评测

**问题**：AI 讲解"生成得好不好"没有量化标准，Mock 模板（81ms）和真实模型（均值 34.8s）到底值不值。

**方案**：纯规则 5 维 100 分打分器（`perf/ai/ai_quality_eval.py`）——结构合规 20 + 要点数 10 + 术语覆盖 30 + 不重复原文 20 + 成本 20。三条基线对比：Mock 输出（本地模板占位）、题库自带题解（熔断降级内容）、真实模型输出。

**证据**（评测模型为 gemini-3.1-flash-lite，20 题；评测直接用 Gemini 系列，线上默认 qwen-plus，二者分属不同接入点；20 题通过 `AI_REAL_IDS` 手动指定题目 id；Mock 和题解为全部 77 题）：

| 来源 | 总分 | 与题解 4-gram 重合率 | 单次耗时 |
| --- | --- | --- | --- |
| 真实模型 | **85.1** | **2.7%** | 34.8s 均值 / 24.9s 中位 |
| Mock 模板 | 75.0 | 1.0% | 81ms |
| 题库题解（降级态） | 59.7 | 91.2% | — |

注：34.8s 为非流式全量生成耗时；线上走 SSE 流式，首 token 未实测，流式链路已实现。真实模型 20 题最低 74.1 分，无一低于 60；与题解 **2.7%** 重合率 vs 题解自身 91.2%，确认在重新解释而非抄题解。Mock 走 warning 标签明写「本地模板占位内容」，降级内容按同一套三节骨架（结论/要点/追问方向）构建，不伪装成模型输出。

**边界**：术语覆盖维度仍奖励抄题解（题解命中率 89.1% 拿 20.9 分 vs 真实模型 15.1），总分仅作三条来源相对参考。影响范围：抄题解的内容可能拿到不低的术语分，单看总分有误导。下一步：给术语覆盖加「重合率高就打折」的闸门，或换 LLM-as-judge。

---

## §3.2 缓存（多级缓存）— 读路径优化

**问题**：题库详情 `GET /api/questionBank/get/vo` 全站最热，冷读 6 条 SQL、RT ~267ms。

**方案**：进程内滑动窗口判热（20 次/10s 才升级进 L1）→ Caffeine L1（10s 短 TTL 兜住广播丢失）→ Redis L2（纯 JSON + TTL 抖动防雪崩）→ Redisson 锁单飞回源 + `__NULL__` 占位防穿透。失效链路：版本号失效 + pub/sub 广播清各实例 L1。

**证据**（JMeter 同机 A/B 压测，20 题库 × 250 题，`pageSize=200`）：

| 场景 | 构建 | QPS | avg/p95/p99 (ms) | SQL 总数 |
| --- | --- | --- | --- | --- |
| 题库详情 20 线程 60s | 基线 | 71.5 | 267 / 338 / 400 | 25,740 |
| 题库详情 20 线程 60s | 两级缓存 | **2,857** | 6.0 / 9 / 11 | 120 |
| 不存在的题库 id 20 线程 30s | 基线 | 2,447 | 7.4 / 10 / 12 | 73,224 |
| 不存在的题库 id 20 线程 30s | 两级缓存 | 2,819 | 6.4 / 10 / 12 | 50 |

> 压测环境：i9-13980HX 24 核 / 16G，JDK 17 本机直跑（默认 JVM 参数；镜像内才注入 `-XX:MaxRAMPercentage=75.0` 等），MySQL / Redis / ES / RabbitMQ 与应用同机，单实例。

混合场景（题库+题目+ES 搜索各 10 线程）：QPS 从 852 → 2,487，每请求 SQL 从 1.30 → 0.67。熔断规则（RT > 3s）全程未触发（最快样本 max 555ms）。

**边界**：缓存收益与访问模式强相关——热点反复读提升 ~40×，随机读 5,000 个 id 仅提升 2-3×。影响范围：收益集中在进入判热窗口（20 次/10s）的 key，长尾随机 id 只靠 L2。下一步：若业务出现长尾热点，先调判热阈值 / L1 容量，重跑同机 A/B 压测后再上线。

**关键文件**：`cache/MultiLevelCache.java`、`application.yml` 中 `cache.multi-level` 段

---

### 存储选型：BitMap 刷题打卡

**问题**：年度刷题日历只需记"某用户某天刷没刷题"，366 天用关系表每行一条记录浪费存储。

**方案**：Redis BitMap `user:practice_calendar:{userId}:{year}`，一年 366 天 = 366 bit ≈ 46 byte。`markPracticeDay(userId)` 用 Redis 原子 SETBIT，同一天重复打卡只占一位（幂等）。`getContinuousDays(userId)` 用 BITCOUNT + BITPOS 计算当前连续天数。练习落库成功后才打卡（业务写入在前，Redis 打卡在后），避免写库失败却留下虚假打卡。

**证据**：SETBIT 幂等（同一天重复打卡只占一位）；`markPracticeDay` / `getContinuousDays` 有单元测试覆盖。

**边界**：跨年度需 key 切换（2026 → 2027），跨年当天连续天数会重置。影响范围：跨年当天连续打卡天数展示归零，可能被当成丢数据反馈。下一步：2027 年 key 切换前与产品确认重置口径。

**关键文件**：`service/impl/UserQuestionPracticeServiceImpl.java`（`markPracticeDay` / `getContinuousDays`）、`constant/RedisConstant.java`（key 定义）

---

## §3.3 数据一致性 — 写路径同步

**问题**：题目 CRUD 后搜索引擎需立即可见，单通道同步在消息丢失/ES 停机时产生不一致。

**方案**：四通道互为补充——① 全量同步 `FullSyncQuestionToEs`（首次建索引/重建）② RabbitMQ 事件驱动（写事务提交后投递 questionId，消费端回查 MySQL 拿最新值，同时清题目详情缓存）③ 水位线定时兜底 `IncSyncQuestionToEs`（补丢消息、死信未处理、ES 停机期间变更）④ 三端对账 `QuestionReconciliationJob`（以 MySQL 为准修 ES 缺文档/版本陈旧/多余文档，修复直投同步队列，任务本身不碰 ES）。搜索接口 ES 不可用时自动降级为数据库分词检索。

一致性口径：**事件是快通道（秒级），水位线是兜底（60s，防事件丢），全量对账是校准（30min，防前两层都漏）**。三层不是冗余——去掉任何一层，剩下两层在特定故障下都补不回来（事件丢了要等水位线；水位线的 `gmtModified` 判断如果因为批量回写漏了行，只有全量对账能发现）。

**证据**：端到端测试 `QuestionSyncMqTest` 覆盖新增/改名/逻辑删除镜像到 ES，以及消息重放幂等。验证命令：`curl http://localhost:9200/question/_count`（应等于题目总数）。

**边界**：兜底与对账任务默认注释掉 `@Component` 避免测试期被调度，取消注释即可开启。影响范围：当前仅事件通道单层生效，丢消息 / ES 停机期间的变更需人工补同步。下一步：接入 Actuator 指标后常态化开启两个任务并配 DLX 堆积告警（前置：先解决本机无中间件时应用启动失败）。

**关键文件**：`mq/RabbitMqConfig.java`、`job/once/FullSyncQuestionToEs.java`、`job/cycle/IncSyncQuestionToEs.java`、`job/cycle/QuestionReconciliationJob.java`

---

## §3.4 安全与风控

### 动态 IP 黑名单（布隆过滤器）

**问题**：爬虫抓题目列表，名单写死重启才能生效；攻击者伪造 `X-Forwarded-For` 就能绕过。

**方案**：四层链路——① IP 识别（只在直连对端是可信代理时才采信 XFF，取链上最后一段，因为 Nginx `proxy_add_x_forwarded_for` 追加的是真实来源）② 自实现布隆前置 + 精确 `HashSet` 复核（布隆说"可能有"再查集合，误判只多一次查询、不造成误封）③ `FilterRegistrationBean` 注册拦截器，命中直接 403 + 业务码 `40300` ④ Nacos 配置中心秒级下发，本地兜底名单在 Nacos 不可用时照常工作。布隆按名单真实条数反推参数：`m = ⌈-n·ln(p)/(ln2)²⌉`、`k = round(m/n·ln2)`。

**证据**：50,000 条名单占 ~**45KB** 堆（hutool 同名实现 OOM）、误判率 **3.07%**（目标 3%）、整桶重建 11ms、Nacos 发布生效 **559ms**、清空名单恢复 132ms。白名单只放松限流不放松黑名单，同一 IP 同时在两个名单时封禁优先。

**边界**：IPv4/v6 双栈爬虫需两条名单；localhost 先解析到 IPv6 回环时本机 curl 测试会返回 200。影响范围：双栈环境只维护 v4 名单时，v6 来源可绕过封禁。下一步：生产出现双栈流量后按 v4 / v6 各建一份名单，布隆参数按各自条数反推。

**关键文件**：`utils/ClientIpResolver.java`、`blackfilter/IpBloomFilter.java`、`blackfilter/IpBlacklist.java`、`blackfilter/BlackIpFilter.java`

---

### 密码存储

**问题**：MD5(全局盐+明文) 无抗彩虹表能力，存量用户不能强制重置密码。

**方案**：升级为 BCrypt 随机盐 + 存量渐进迁移。新密码一律 BCrypt；登录先按账号查人再验密，MD5 校验通过说明拿到了正确明文，就地 `updateById` 写回 BCrypt，下次登录直接走 BCrypt。非法/空密文统一 fail closed 返回校验失败，不给 500。

**证据**：密码散列契约单元测试覆盖 MD5 校验路径、BCrypt 校验路径、空密文 fail closed 三条分支。

**关键文件**：`common/PasswordUtils.java`

---

### AI Token 日配额

**问题**：AI 讲解和 Agent 调用都花钱，无限制免费调用会被刷爆成本。

**方案**：按「用户 + 日期」在 Redis 存两个计数器（`user:ai_quota:{userId}:{date}:turns` / `:tokens`），TTL 到次日零点自动清空。轮次限制用先占位再回滚：`turns.incrementAndGet()` 先自增占位 → 超限则 `decrementAndGet()` 回滚返回 false。Token 在每轮结束后累加（生成完才知道真实用量）。默认配额：每日 200 轮次、200,000 tokens，`application.yml` `mianshiya.ai.quota` 段可调。

**证据**：`AiQuotaServiceTest` 覆盖占位 / 超限回滚 / 正常累加三条分支。

**边界**：极限并发下仍可能有短暂超占窗口，由 token 配额兜底。影响范围：单轮内并发请求可短暂超占轮次，token 计费略超配额。下一步：维持现状；若实测被刷穿，再改 Lua 脚本原子扣减。

**关键文件**：`agent/AiQuotaService.java`、`agent/AiQuotaServiceTest.java`

---

## §3.5 部署与 CI

**问题**：前后端 + 4 依赖（MySQL/Redis/ES/RabbitMQ）本地跑需手动逐个启动，环境差异导致"在我机器上能跑"。

**方案**：配置全外部化（`${ENV:默认值}`）、多阶段镜像（后端 `temurin:17-jre-jammy` + 非 root 运行 + `HEALTHCHECK` + `exec java` 配合 `graceful` 停机，实测 `docker stop` **1.3s** 内退出 143）、SSR 与浏览器分址（SSR 读 `API_BASE_URL` 运行时注入，浏览器读 `NEXT_PUBLIC_API_BASE_URL` 构建时内联）。

**证据**：

```bash
docker compose up -d --build    # 4 依赖 + 后端 + 前端，healthy 即就绪
```

CI 三个并行 job：后端编译 + 43 单测、前端 ESLint + Next Build、两个镜像构建（`cache-from/to: type=gha` 复用层）；境外 runner 自动切回官方 Docker 源和 Maven 源。

**镜像分层**：先 COPY pom 再 COPY 源码——层缓存按指令顺序逐层比对，pom 不变时「下载依赖」层直接复用，改业务代码不触发依赖重下。依赖层不用 `dependency:go-offline`（pom 里曾有 system scope 本地 jar，go-offline 会把它误送去中央仓库导致构建失败），改用 BuildKit `--mount=type=cache` 挂本地仓库；Maven settings 必须放在挂载目录之外（`/opt/maven-settings.xml` + `mvn -s`），否则被缓存挂载盖掉、镜像源静默不生效。

**1.3s 停机是怎么测的**：直接取 `docker stop <backend>` 的返回时长——Docker 先发 SIGTERM，等满超时（默认 10s）才 SIGKILL；容器 1.3s 内自行退出、退出码 143（SIGTERM 主动结束，而非 137 强杀），再对照日志里的 graceful shutdown 完成行交叉验证。三个前提缺一不可：`exec java` 让 JVM 成为 PID 1、`server.shutdown=graceful` 先停收新请求、`timeout-per-shutdown-phase` 给在途请求 10s 上限。

**CI 三 job 各防什么**：① 后端编译 + 43 单测——防不依赖中间件的主链路逻辑回归；② 前端 ESLint + Next Build——防类型错误与构建产物损坏；③ 两个镜像构建（BuildKit 层缓存 + gha 复用层）——防 Dockerfile 改动与依赖拉取回归。需要 MySQL/Redis/ES/RabbitMQ 四件套的集成测试明确留在本地跑。

---

## §3.6 可观测性

### 全链路 traceId

**问题**：一次请求跨 Filter → Controller → Service → Mapper → Redis/ES/RabbitMQ，日志分散，排查问题时不知道哪些行属于同一次请求。

**方案**：`TraceContext` 工具类集中管理 MDC 读写（格式校验防 Header 注入）；`TraceIdFilter`（`OncePerRequestFilter`，`@Order(HIGHEST_PRECEDENCE+10)` 排在黑名单 Filter 之后）HTTP 入站注入 16 位短 UUID 或从 `X-Trace-Id` Header 透传；`MdcTaskDecorator` 注册到 `aiStreamExecutor` 线程池透传 `@Async`；`TraceIdPostProcessor` 在 RabbitMQ 生产端塞 Header、`TraceIdConsumerAspect` 消费端切面从 Header 取 traceId 塞 MDC；`TraceIdScheduledAspect` 给 `@Scheduled` 定时任务自动生成 `sched-` 前缀 traceId；`AgentController` 的 SSE traceId 改为复用 MDC 值，Filter 未生效时打 warn 让问题可观测。`logback-spring.xml` pattern 配置 `%X{traceId:-N/A}`，所有日志自动携带。

**证据**：后端日志格式 `[traceId=abc123def456...]` 贯穿 Controller → Service → Mapper → Redis/ES/RabbitMQ；Agent SSE meta payload 的 traceId 与全链路日志一致。

**边界**：未覆盖第三方回调（外部系统无 Header 透传能力）；HTTP 出站拦截器未写（项目无 RestTemplate/WebClient 调外部）。影响范围：当前无出站调用，此缺口为零；一旦接入外部 HTTP 依赖，该链路日志将无法串联。下一步：引入首个外部 HTTP 客户端时补出站拦截器透传 traceId。

**关键文件**：`config/TraceContext.java`、`config/TraceIdFilter.java`、`config/MdcTaskDecorator.java`、`config/TraceIdScheduledAspect.java`、`mq/TraceIdPostProcessor.java`、`mq/TraceIdConsumerAspect.java`、`src/main/resources/logback-spring.xml`

---

## §4 已知限制 / 未落地项

### 4.1 设计取舍（有意这样选的，不是能力不够）

1. **ES 兜底同步 / 三端对账定时任务**：默认注释掉 `@Component` 避免测试期被调度，取消注释即可开启
2. **Nacos 动态黑名单**：默认关闭（`BLACKLIST_NACOS_ENABLED=false`），启用需单独部署 Nacos Server（`docker compose --profile nacos up -d nacos`）
3. **Next.js ISR 取舍**：题库详情页为配合后端版本号秒级失效链路，保留 `force-dynamic` 而未启用 60s ISR 缓存
4. **熔断规则未触发**：实测最快样本 RT 仅 555ms，熔断阈值（3s）全程未触发，降级分支未被压到

### 4.2 待加强 / 未完成

1. **完整链路验证**：ES/RabbitMQ 四通道同步代码全量就绪，本地精简模式跳过装配，未启用完整链路验证
2. **AI Key 管理**：本地从 CSV 读取注入进程环境变量，生产部署需改用环境变量或密钥管理
3. **AI 讲解缓存隔离**：讲解缓存 TTL 6 小时，provider 切换时旧缓存仍返回旧结果；可把 provider/model 纳入缓存 key 解决
4. **生产部署**：HTTPS、同域 Nginx 反代 `/api`、Cookie SameSite、日志脱敏未在真实域名下走通

### 4.3 架构图中未落地项（明确规划缺口）

1. Nginx 反代
2. Actuator + Micrometer
3. Grafana 告警
4. **UI 自动化测试**：墨师交互、主题、logo 目前手测，未补 Playwright 用例

---

## §5 测试覆盖与 CI

### 5.1 单元测试（不依赖中间件）

43 个用例覆盖：Sentinel 规则持久化、客户端 IP 识别、黑名单拦截、黑名单重建、布隆尺寸、可信来源白名单、AI 提示词装配、Mock 生成、流式切块、降级回落、密码散列契约、Gemini Provider 装配/解析/重试。

运行：`mvn -B test -Dtest=<类名列表>`

### 5.2 集成测试（依赖 MySQL + Redis + ES + RabbitMQ）

| 测试类 | 覆盖场景 |
| --- | --- |
| `FullSyncQuestionToEsTest` | 存量题目全量灌 ES |
| `QuestionSyncMqTest` | 新增/改名/逻辑删除镜像到 ES，消息重放幂等 |
| `MultiLevelCacheTest` / `BankDetailCacheTest` | JSON 往返、空值占位、并发单飞、热点升级、TTL 抖动、写入失效 |

### 5.3 CI

`.github/workflows/ci.yml` 三个并行 job：后端编译 + 43 单测、前端 ESLint + Next Build、两个 Docker 镜像构建（BuildKit 层缓存 + `cache-from/to: type=gha` 复用层）。境外 runner 自动切回官方 Docker 源和 Maven 源。

---

## 关键文件清单

### AI 核心

| 文件 | 作用 |
| --- | --- |
| `agent/AgentLoop.java` | ReAct 循环执行引擎，默认 6 步上限 |
| `agent/AgentSession.java` | 会话类型：INTERVIEW / SOLVE / PRACTICE / BANK / CHAT |
| `agent/ToolRegistry.java` | 工具注册与按会话类型过滤 |
| `agent/ContextSummarizer.java` | 12 轮以上自动滑窗压缩，放 System 位 |
| `agent/AiQuotaService.java` | INCR 占位 + DECR 回滚日配额 |
| `agent/rag/RagRetrievalService.java` | BM25 + dense_vector → RRF(k=60) 融合 |
| `agent/rag/QuestionChunker.java` | 段落切分 |
| `mcp/McpController.java` | JSON-RPC 2.0 over HTTP+SSE 端点 |

### 缓存

| 文件 | 作用 |
| --- | --- |
| `cache/MultiLevelCache.java` | Caffeine L1 + Redis L2 + Redisson 锁单飞 |
| `cache/MultiLevelCacheProperties.java` | 2048 条 / 10s 短 TTL / 600s ± 300s 抖动 |
| `cache/BankDetailCache.java` | 题库详情缓存，版本号失效 |

### 一致性

| 文件 | 作用 |
| --- | --- |
| `job/once/FullSyncQuestionToEs.java` | 全量同步，首次建索引/重建 |
| `job/cycle/IncSyncQuestionToEs.java` | 水位线兜底，补丢消息 |
| `job/cycle/QuestionReconciliationJob.java` | 三端对账，MySQL 为准 |
| `mq/RabbitMqConfig.java` | 事件驱动通道，AFTER_COMMIT 才发 |

### 安全

| 文件 | 作用 |
| --- | --- |
| `blackfilter/IpBloomFilter.java` | 自实现参数反推布隆，双哈希 Kirsch–Mitzenmacher |
| `blackfilter/IpBlacklist.java` | 布隆前置 + HashSet 复核 |
| `blackfilter/BlackIpFilter.java` | `FilterRegistrationBean`，403 + 业务码 40300 |
| `utils/ClientIpResolver.java` | 可信代理 XFF 最后一段 + IPv4/IPv6 双栈 |
| `common/PasswordUtils.java` | MD5 → BCrypt 渐进迁移，fail closed |

### 可观测性

| 文件 | 作用 |
| --- | --- |
| `config/TraceContext.java` | MDC 集中读写，格式校验 |
| `config/TraceIdFilter.java` | `@Order(HIGHEST_PRECEDENCE+10)`，黑名单之后 |
| `config/MdcTaskDecorator.java` | `aiStreamExecutor` 线程池透传 |
| `config/TraceIdScheduledAspect.java` | `sched-` 前缀 traceId |
| `src/main/resources/logback-spring.xml` | `%X{traceId:-N/A}` pattern |
