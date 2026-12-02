# 面试刷题平台 · 后端

基于 Spring Boot 2.7 + Java 17 的面试刷题平台后端，提供用户、题库 / 题目、搜索、刷题记录、AI 讲解、AI Agent 等接口。

完整项目介绍、前端说明、架构设计与性能数据见 [根目录 README](../README.md)。

## 技术栈

- Spring Boot 2.7.2、Java 17、Maven Wrapper
- Spring MVC、Spring AOP、Spring Scheduler、Spring Transaction
- MyBatis-Plus、MySQL 8、Druid 连接池
- Redis、Redisson（分布式锁、BitMap、缓存）
- Caffeine + Redis 两级缓存
- Elasticsearch 7.17.9 + IK 中文分词
- RabbitMQ（题目变更同步 ES、死信队列）
- Sentinel（限流、熔断、热点参数限流）
- Sa-Token（登录鉴权、同端登录互斥）
- Knife4j / Swagger（接口文档）
- Hutool、Lombok、JUnit5
- AI：OpenAI 兼容 Chat Completions；当前接入阿里云百炼 `qwen-plus`；RAG 支持 mock / 百炼 embedding，rerank 可选

## 目录结构

```text
mianshiya-next-backend/
├─ src/main/java/com/leisure/mianshiya/
│  ├─ controller/                 # REST 接口
│  ├─ service/                    # 业务逻辑
│  ├─ mapper/                     # MyBatis-Plus Mapper
│  ├─ model/                      # entity / dto / vo / enums
│  ├─ cache/                      # Caffeine + Redis 多级缓存
│  ├─ mq/                         # RabbitMQ 生产/消费、ES 同步
│  ├─ job/                        # 全量/增量同步、对账定时任务
│  ├─ ai/                         # AI 讲解、Prompt、流式输出、降级
│  ├─ agent/ mcp/                 # AI Agent / MCP 工具调用
│  ├─ blackfilter/                # IP 黑白名单、布隆过滤器、Nacos 监听
│  ├─ sentinel/ satoken/          # 限流熔断、登录鉴权
│  ├─ guard/                      # 内容与操作防滥用
│  ├─ config/                     # 配置类
│  ├─ common/ exception/ utils/   # 通用响应、异常、工具
│  └─ wxmp/                       # 微信相关（保留）
├─ src/main/resources/            # application*.yml、mapper XML、Sentinel 规则
├─ sql/                           # 建表与初始化数据
├─ perf/                          # JMeter 压测、AI 质量评测
├─ doc/                           # 接口截图等
├─ Dockerfile
├─ pom.xml
└─ mvnw / mvnw.cmd
```

## 快速启动

### 方式一：一键脚本（当前 Windows 环境推荐）

在仓库根目录双击 `start-all.bat`。脚本会检查 JDK17、Node/npm、MySQL `3308`、Redis `6379`，自动选择核心模式或完整模式，启动后端 `8101` 和前端 `3000`，日志写到 `.logs/`。

停止：双击 `stop-all.bat`。

### 方式二：手工启动

当前机器没有 ES / RabbitMQ 时（核心模式）：

```powershell
cd mianshiya-next-backend
$env:SPRING_AUTOCONFIGURE_EXCLUDE="com.alibaba.cloud.sentinel.custom.SentinelAutoConfiguration,org.springframework.boot.autoconfigure.data.elasticsearch.ElasticsearchRepositoriesAutoConfiguration"
$env:SPRING_RABBITMQ_HOST="false"
.\mvnw.cmd spring-boot:run
```

完整模式（在仓库根目录执行，先启动 Docker 依赖）：

```bash
docker compose up -d mysql redis elasticsearch rabbitmq
cd mianshiya-next-backend
./mvnw spring-boot:run
```

默认端口 `8101`，接口文档 http://localhost:8101/api/doc.html，演示账号 `user1 / 12345678`。

## 关键配置

配置来自 `src/main/resources/application.yml`，均支持环境变量注入：

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `SERVER_PORT` | `8101` | 后端端口 |
| `DB_HOST` / `DB_PORT` / `DB_NAME` | `localhost` / `3308` / `mianshiya` | MySQL 连接 |
| `DB_USERNAME` / `DB_PASSWORD` | `root` / `123456` | MySQL 账号 |
| `REDIS_HOST` / `REDIS_PORT` | `localhost` / `6379` | Redis 连接 |
| `SPRING_RABBITMQ_HOST` | `localhost` | 设为 `false` 可关闭 MQ 消费者（核心模式） |
| `AI_PROVIDER` | `mock` | `mock` 或 `gemini`（历史枚举名，实际走 OpenAI 兼容端点） |
| `GEMINI_API_KEY` | 空 | 真实模型 Key；`gemini` 模式下必填，否则启动失败 |
| `AI_MODEL` | `models/gemini-3.1-flash-lite` | 当前本机使用 `qwen-plus` |
| `AI_BASE_URL` | Google OpenAI 兼容端点 | 当前本机指向阿里云百炼兼容端点 |
| `AI_TIMEOUT_SECONDS` | `30` | 一键脚本设置为 `60` |
| `AI_PROMPT_VERSION` | `v1` | 提示词版本；修改 Prompt 时必须同步修改 |
| `BLACKLIST_IPS` / `WHITELIST_IPS` | 空 | IP 黑 / 白名单，逗号分隔 |
| `BLACKLIST_NACOS_ENABLED` | `false` | 是否启用 Nacos 动态黑名单 |

### AI 配置说明

- 默认 `mock`：使用本地模板生成讲解，不需要 Key，适合无网络或无密钥时启动。
- 真实模型：设置 `AI_PROVIDER=gemini`、`GEMINI_API_KEY`、`AI_MODEL`、`AI_BASE_URL`。
- 一键脚本会从本机 CSV 读取 Key，只注入进程环境变量，不写入仓库、不打印明文；使用 `start-all.bat -MockAi` 可切回 mock。
- 讲解结果有 6 小时缓存（`mianshiya.ai.explain-cache-ttl-seconds`）；切换 mock / 真实模型后，旧题目仍可能命中旧缓存，这是当前待优化项。

## 测试与 CI

- 不依赖中间件的单测可在本地直接运行，命令与用例清单见根 README「CI」一节。
- 完整集成测试需要 MySQL / Redis / Elasticsearch / RabbitMQ 四件套全部可用。
- GitHub Actions 配置见 `.github/workflows/ci.yml`。

## 当前完成情况

| 模块 | 状态 | 说明 |
| --- | --- | --- |
| 用户 / 登录 / 注册 / 权限 | 已完成 |  |
| 题库 / 题目 CRUD、批量操作 | 已完成 |  |
| 刷题记录与日历 | 已完成 |  |
| 多级缓存 | 已完成 | Caffeine L1 + Redis L2、热点判热、空值占位、单飞回源、版本号失效 |
| ES 搜索与同步 | 代码完成 | 当前机器未启 ES，核心模式下搜索降级到数据库 |
| RabbitMQ 事件同步 | 代码完成 | 当前机器未启 MQ，核心模式下关闭消费者 |
| AI 讲解（SSE / 缓存 / 降级） | 基本完成 | HTTP 讲解已用 `qwen-plus` 验证；SSE 流式与降级链路由代码 / 单测覆盖，待前端联调复验 |
| AI Agent / RAG / MCP | 部分完成 | 代码与配置就绪，完整链路依赖真实模型 / ES，待系统验证 |
| 安全与风控 | 已完成 | Sentinel、IP 黑白名单、Sa-Token、BCrypt、AI 日配额 |
| Docker 部署 | 部分完成 | Dockerfile 与 compose 已就绪，本机 Docker 未运行，未做整套复验 |

## 待完成 / 优化

1. **完整模式复验**：启动 Docker Desktop 后拉起 MySQL / Redis / ES / RabbitMQ，执行 `FullSyncQuestionToEsTest` 或全量同步任务，把存量题目灌进 ES。
2. **AI Key 管理**：当前从本机 CSV 读取，仅适合本地；部署时改为环境变量或密钥管理，禁止写入仓库和镜像。
3. **AI 缓存隔离**：把 `provider` / `model` 纳入讲解缓存 key，或在 mock / 真实模型切换时清理旧缓存。
4. **集成测试**：在完整四件套环境下补跑 ES 同步、RabbitMQ 消费、搜索与 AI 链路测试。
5. **生产部署**：补齐 HTTPS、同域 Nginx 反代 `/api`、Cookie SameSite、密钥与日志脱敏等生产安全项。

## 相关文档

- [根目录 README](../README.md)：项目介绍、前端、快速启动、架构与性能数据
- [架构设计](../docs/ARCHITECTURE.md)：分层架构、优化项与已知缺口
- [接口文档](http://localhost:8101/api/doc.html)：本地启动后访问
