# 面试刷题平台

> Next.js 14 + Spring Boot 企业级面试刷题平台，集成 ReAct Agent + RAG 混合检索、多级缓存、事件驱动 ES 同步、布隆 IP 黑名单与 AI 讲解量化评测。

## 项目简介

- 按题库 + 标签 + 关键词组织的在线刷题，Markdown 题解、年度刷题日历（Redis BitMap，一年 366 天 ≈ 46 byte）
- AI 讲解（SSE 流式 + 落库缓存秒出）、ReAct Agent 陪练、模拟面试、解题助手（5 种会话形态各自独立对话线程）
- 多级缓存（Caffeine L1 + Redis L2 + 滑动窗口判热），题库详情热点 QPS 71.5 → **2,857**（~40×），命中率 99.99%
- ES 四通道一致性（全量 + RabbitMQ 事件驱动 + 水位线兜底 + 三端对账），ES 停机自动降级为数据库分词检索
- 动态 IP 布隆黑名单（Nacos 热下发 **559ms** 生效）+ Sentinel 限流熔断 + AI Token 日配额（200 轮 / 20 万 tokens）
- 蓝白主题品牌形象，前端内置 5 状态小水獭「墨师」AI 助手（悬浮窗 + 面板，独立 AI 宿主架构）

---

## 核心能力

| # | 亮点 | 一句话（含关键数字） | 详见 |
| --- | --- | --- | --- |
| 1 | RAG + Agent | BM25 + dense_vector → RRF(k=60) 融合检索；ReAct 循环 + 7 业务工具 + MCP JSON-RPC 2.0 端点 | [架构 §3.1](docs/ARCHITECTURE.md#ai-能力-rag--agent) |
| 2 | AI 讲解可量化 | 5 维 100 分打分器，真实模型 **85.1** vs Mock 75.0 vs 题解 59.7；重合率 **2.7%** 确认重新解释 | [架构 §3.1.3](docs/ARCHITECTURE.md#ai-讲解可量化评测) |
| 3 | 多级缓存 | Caffeine L1 + Redis L2 + 进程内滑窗判热，题库详情 QPS 71.5 → **2,857**（~40×），命中率 99.99% | [架构 §3.2](docs/ARCHITECTURE.md#缓存-多级缓存) |
| 4 | ES 四通道一致性 | 全量 + MQ 事件驱动 + 水位线兜底 + 三端对账，ES 停机自动降级 | [架构 §3.3](docs/ARCHITECTURE.md#数据一致性--写路径同步) |
| 5 | IP 布隆黑名单 | 自实现参数反推公式，50,000 条 ~**45KB**，误判 **3.07%**，Nacos **559ms** 热下发 | [架构 §3.4.1](docs/ARCHITECTURE.md#动态-ip-黑名单-布隆过滤器) |
| 6 | 安全风控 | Sentinel 限流熔断 + Sa-Token + 布隆黑名单 + Token 配额 + BCrypt 渐进迁移 | [架构 §3.4](docs/ARCHITECTURE.md#安全与风控) |
| 7 | AI Token 日配额 | INCR 占位 + DECR 回滚，200 轮 / 20 万 tokens / 日 | [架构 §3.4.3](docs/ARCHITECTURE.md#ai-token-日配额) |
| 8 | 容器化部署 | 多阶段镜像 + graceful 停机，`docker stop` **1.3s** 退出 | [架构 §3.5](docs/ARCHITECTURE.md#部署与-ci) |

---

## 架构总览

![运行时分层架构](docs/architecture/architecture.png)

系统五层协作：**前端 SSR / 浏览器**（Next.js 14 App Router，蓝白主题 + 墨师 AI 助手）→ **后端业务层**（Spring Boot 2.7，Controller/Service/Mapper 分层）→ **AI 能力层**（ReAct Agent Loop + RAG 混合检索 + MCP 工具端点）→ **加速与安全层**（Caffeine/Redis 两级缓存 + Sentinel + Sa-Token + 布隆黑名单）→ **存储与一致性层**（MySQL 主存储 + ES 搜索/向量 + RabbitMQ 事件驱动同步）。

**主线**：系统以 AI 能力为核心，按「AI → 读路径（缓存）→ 写路径（一致性）→ 安全 → 部署」五层展开，安全层在 AI 调用前闸口。

> 架构图灰底 `<<未落地>>` 框（Nginx 反代、Actuator + Micrometer、Grafana 告警）为设计规划，不标记已实现。MDC traceId 已落地。详细设计见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

---

## 技术栈

| 角色 | 技术 |
| --- | --- |
| 前端 | Next.js 14 (App Router) · React 18 · Redux Toolkit · 蓝白主题 · 墨师 AI 助手 |
| 后端 | Spring Boot 2.7 · Java 17 · MyBatis-Plus · Sa-Token |
| 数据 | MySQL 8 · Redis 7 (Redisson) · Caffeine · Elasticsearch 7.17 (IK 中文分词) · RabbitMQ |
| 安全风控 | Sentinel · Nacos · 自实现布隆 IP 黑名单 · BCrypt 渐进迁移 |
| AI 能力 | ReAct Agent Loop · RAG (BM25 + dense_vector + RRF k=60) · OpenAI 兼容（线上 qwen-plus / 评测 gemini-3.1-flash-lite） · MCP JSON-RPC 2.0 over HTTP+SSE |
| 运维部署 | Docker Compose · GitHub Actions · MDC traceId 全链路 · Sentinel 限流熔断 · Druid 连接池 |

> **EOL 声明**：Spring Boot 2.7（2023-11 结束 OSS 维护）、Elasticsearch 7.17（2025-04 结束维护、2026-01 结束支持，官方 EOL 页口径）均已越过官方生命周期，生产升级前需评估迁移成本。

---

## 目录结构

```text
mianshiya-next-master/
├── mianshiya-next-frontend/          # Next.js 14 App Router
│   ├── src/app/                       # 首页、题库、题目、搜索、AI、面试、管理
│   ├── src/components/                # 墨师 AiAssistant、题目 AI 面板
│   ├── src/ai-host/                   # ★ 新版 AI 宿主（PanelShell + FloatingOrb）
│   ├── src/libs/                      # request.ts、aiStream.ts、agentStream.ts
│   └── public/assets/                 # 带学士帽水獭 logo、分类图标
├── mianshiya-next-backend/            # Spring Boot 2.7 + Java 17
│   ├── src/main/java/com/leisure/mianshiya/
│   │   ├── controller/ service/ mapper/ model/   # 分层业务
│   │   ├── ai/ agent/ mcp/                       # ★ AI 核心：讲解、Agent、MCP 端点
│   │   ├── cache/                                # MultiLevelCache 两级缓存
│   │   ├── mq/ job/                              # RabbitMQ 同步 + 定时对账
│   │   ├── blackfilter/ sentinel/ satoken/       # 安全风控
│   │   └── config/ common/ utils/                # 配置与通用
│   ├── src/main/resources/                        # application.yml、mapper XML
│   ├── sql/                                      # 建表 + 示例数据
│   ├── perf/                                     # JMeter 压测 + AI 评测
│   └── Dockerfile
├── docker/                             # ES IK 镜像
├── docs/                               # 架构图 (PlantUML)、详细技术文档
├── .scripts/                           # 一键启停、验证脚本
├── start-all.bat / stop-all.bat        # Windows 一键启停
├── docker-compose.yml                  # MySQL + Redis + ES + RabbitMQ + backend + frontend
└── README.md
```

---

## 快速开始

### 环境依赖

| 组件 | 本地精简模式 | Docker 完整链路 |
| --- | --- | --- |
| JDK 17 | ✅ 必需 | —（镜像内含） |
| Node 24+ | ✅ 必需 | —（镜像内含） |
| MySQL 8 | ✅ 必需（默认端口 3308） | ✅ 自动拉起 |
| Redis 6+ | ✅ 必需（默认端口 6379） | ✅ 自动拉起 |
| Elasticsearch 7.17 | 自动跳过装配，搜索降级为数据库分词 | ✅ 自动拉起（IK 中文分词） |
| RabbitMQ | 自动跳过装配 | ✅ 自动拉起 |
| Docker Desktop | 可选 | ✅ 必需 |

### 路径一：本地精简模式（推荐，双击即用）

根目录双击 `start-all.bat`，一键完成：JDK/Node 检查 → 清理 3000/8101 端口 → 启动后端 → 启动前端 → 打开浏览器。

```powershell
# 可选参数
start-all.bat -MockAi        # 强制本地 mock AI，不需要 API Key
start-all.bat -NoBrowser     # 启动后不自动打开浏览器
start-all.bat -DbPort 3399   # MySQL 不在 3308 时指定端口
start-all.bat -Stop          # 只停止前后端
```

后端 http://localhost:8101/api，接口文档 http://localhost:8101/api/doc.html
前端 http://localhost:3000

### 路径二：Docker 完整链路

```bash
# 1. 拉起依赖
docker compose up -d mysql redis elasticsearch rabbitmq
docker compose ps    # 等待所有服务变 healthy

# 2. 把存量题目灌进 ES（搜索接口默认走 ES）
cd mianshiya-next-backend
./mvnw test -Dtest=FullSyncQuestionToEsTest

# 3. 构建并启动前后端
docker compose up -d --build
docker compose ps    # backend/frontend 变 healthy 即就绪
```

前端 http://localhost:3001，接口 http://localhost:8101/api

> Next.js dev 模式下动态详情页 (`/bank/[id]`、`/question/[id]`) 可能因 `getStaticPathsWorker` 子进程 fork 问题整页 500。演示推荐 `npm run build && npx next start -p 3000`，响应从 2~4s 降到 0.05~0.6s。

---

## 相关文档

- [架构设计与技术实证](./docs/ARCHITECTURE.md)
- [业务价值与场景说明](./docs/BUSINESS.md)
- [项目面试准备（简历 + 高频问答）](./docs/项目面试准备.md)

---

## 说明

本项目用于学习、演示和二次开发。AI Token 日配额、布隆黑名单等安全策略仅覆盖演示级防护，生产部署需补齐 HTTPS、同域 Nginx 反代、Cookie SameSite、日志脱敏、多实例验证与可观测性告警。

> 架构图灰底 `<<未落地>>` 框（Nginx 反代、Actuator + Micrometer、Grafana 告警）为设计规划，不标记已实现。详细边界见 [docs/ARCHITECTURE.md §4](docs/ARCHITECTURE.md)。
