# 面试刷题平台

## 项目介绍

深入业务场景的企业级实战项目，基于 Next.js 服务端渲染 + Spring Boot + Redis + MySQL + Elasticsearch 的 面试刷题平台。

管理员可以创建题库、题目和题解，并批量关联题目到题库；用户可以注册登录、分词检索题目、在线刷题并查看刷题记录日历等。

项目涉及大量企业级新技术的讲解，比如使用数据库连接池、热 Key 探测、缓存、高级数据结构来提升性能。通过流量控制、熔断、动态 IP 黑白名单过滤、同端登录冲突检测、分级反爬虫策略来提升系统和内容的安全性。




## 当前环境与一键启动（2026-12-01）

> 这一节描述本机当前实际可运行的形态；下面「快速启动」是按 Docker 全依赖从零启动的完整流程，两套路径按需选择。

### 当前环境

| 项 | 当前值 |
| --- | --- |
| 操作系统 / Shell | Windows + PowerShell 5 |
| JDK | 17（`JAVA_HOME` 已指向 JDK17） |
| Node / npm | Node 24 / npm 11 |
| MySQL | 本机 `3308` 已启动，库 `mianshiya`，默认 `root / 123456` |
| Redis | 本机 `6379` 已启动 |
| Docker Desktop | 未运行 |
| Elasticsearch / RabbitMQ | 未启动 |
| 运行模式 | 核心模式：禁用 ES 搜索/同步与 MQ 消费 |
| 前端 / 后端 | http://localhost:3000 / http://localhost:8101/api |

### 一键启动（推荐）

根目录双击：

- `start-all.bat`：检查依赖 → 启动后端 → 启动前端 → 等待端口就绪 → 打开浏览器
- `stop-all.bat`：停止前端和后端（不停止 MySQL / Redis）

脚本会处理这些常见问题：

1. 检查 JDK17、Node/npm、前后端目录
2. 清理占用 `3000` / `8101` 的旧进程
3. 检查 MySQL `3308`、Redis `6379`；缺失时尝试通过 Docker Desktop 拉起
4. 有 ES/RabbitMQ 时自动走完整模式，没有则走核心模式
5. 后端用 `mvnw spring-boot:run`，前端用 `npm run dev -- -p 3000`
6. 前端启动失败会自动清理 `.next` 重试一次
7. 日志写到 `.logs/backend.*.log`、`.logs/frontend.*.log`

常用参数：

```powershell
start-all.bat -Full          # 尝试用 Docker 启动 ES/RabbitMQ，启用完整功能
start-all.bat -MockAi        # 使用本地 mock AI，不读取 API Key
start-all.bat -NoBrowser     # 启动后不自动打开浏览器
start-all.bat -DbPort 3399   # MySQL 不在 3308 时指定端口
start-all.bat -Stop          # 只停止前后端
```

### 真实 AI 模型

当前默认接阿里云百炼的 `qwen-plus`（OpenAI 兼容端点），由一键脚本把 Key 注入进程环境变量，不写入仓库、不打印明文：

- 当前机器默认：真实模型（脚本能找到 CSV 时）
- CSV 不存在：自动回退 mock
- `start-all.bat -MockAi`：强制本地 mock，不需要 Key
- `start-all.bat -ApiKeyCsv <你的 apiKey.csv> -AiModel <模型名>`：换 Key 或换模型

后端配置里真实 provider 仍沿用历史枚举名 `gemini`，实际请求的是 `AI_BASE_URL` 指向的 OpenAI 兼容端点；相关变量：`AI_PROVIDER`、`AI_MODEL`、`AI_BASE_URL`、`GEMINI_API_KEY`、`AI_TIMEOUT_SECONDS`。

手工启动见下面「快速启动」；当前机器没有 ES/RabbitMQ，后端需要带核心模式环境变量启动，前端固定 3000 端口。

## 项目结构

```text
mianshiya-next-master/
├─ mianshiya-next-frontend/              # Next.js 14 App Router 前端
│  ├─ src/app/                           # 首页、题库、题目、搜索、面试、AI、管理、用户
│  ├─ src/components/                    # 墨师 AiAssistant、题目 AI 面板、页脚等
│  ├─ src/layouts/BasicLayout/           # 顶部导航、搜索框、全局布局
│  ├─ src/api/                           # OpenAPI 生成的接口客户端
│  ├─ src/stores/                        # Redux Toolkit 全局状态
│  ├─ src/access/                        # 前端权限控制
│  └─ public/assets/                     # 分类图标、带学士帽水獭 logo
├─ mianshiya-next-backend/               # Spring Boot 2.7 + Java 17 后端
│  ├─ src/main/java/com/leisure/mianshiya/
│  │  ├─ controller/ service/ mapper/ model/    # 分层业务
│  │  ├─ cache/ mq/ job/                        # 多级缓存、ES 同步、定时对账
│  │  ├─ ai/ agent/ mcp/                        # AI 讲解、Agent、MCP
│  │  ├─ blackfilter/ sentinel/ satoken/ guard/ # 安全与风控
│  │  └─ config/ common/ exception/ utils/      # 配置与通用能力
│  ├─ src/main/resources/                # application*.yml、mapper XML、Sentinel 规则
│  ├─ sql/                               # 建表与初始化数据
│  ├─ perf/                              # JMeter 压测与 AI 质量评测
│  └─ Dockerfile
├─ docker/                               # Elasticsearch IK 镜像等
├─ docs/                                 # 架构图与设计说明
├─ .scripts/start-dev.ps1                # 一键启动核心脚本
├─ start-all.bat / stop-all.bat          # Windows 一键启停
├─ docker-compose.yml                    # 依赖 + 前后端编排
└─ README.md
```

品牌化相关文件集中在：

- 墨师形象：`mianshiya-next-frontend/src/components/AiAssistant/MoShi.tsx`
- 状态动画：`mianshiya-next-frontend/src/components/AiAssistant/moshi.css`
- 停靠/气泡/点击弹跳：`mianshiya-next-frontend/src/components/AiAssistant/assistant.css`
- 带学士帽 logo：`mianshiya-next-frontend/public/assets/logo-otter-cap-*`、`src/app/icon.svg`、`src/app/favicon.ico`

## 当前完成情况

| 模块 | 状态 | 说明 |
| --- | --- | --- |
| 蓝白主题 | 已完成 | 主色 `#2b4e9e` / `#5b93e8` / `#17254d`，首页、题库、题目、面试、AI 面板统一 |
| 墨师小水獭 | 已完成 | 待机/思考/输出/睡眠/答对 5 种状态，靠边停靠、气泡、点击弹跳、水波纹、随机回应 |
| 品牌图标 | 已完成 | 带学士帽水獭作为 favicon、标题栏、登录/注册 logo，含 apple-touch-icon |
| 一键启动 | 已完成 | `start-all.bat` / `stop-all.bat`，核心模式与完整模式自动切换 |
| 真实 AI | 已完成 | `qwen-plus`（阿里云百炼 OpenAI 兼容端点），Key 只注入进程环境变量 |
| 核心业务 | 已完成 | 首页、题库列表/详情、题目列表/详情、登录注册、用户中心、管理端、AI 陪练 |
| 多级缓存 | 已完成 | Caffeine L1 + Redis L2、热点判热、空值占位、单飞回源、版本号失效 |
| 搜索与同步 | 部分完成 | 代码已就绪；当前机器未启 ES/RabbitMQ，核心模式下搜索降级到数据库 |
| 安全与风控 | 已完成 | Sentinel、IP 黑白名单、Sa-Token、BCrypt、AI 日配额 |
| AI Agent / RAG / MCP | 部分完成 | 代码与配置已就绪；完整链路依赖真实模型/ES，目前主要验证了 AI 讲解 |
| Docker 部署 | 部分完成 | compose 与 Dockerfile 已就绪；本机 Docker 未运行，整套编排未复验 |
| CI / 测试 | 已配置 | GitHub Actions 已配置；不依赖中间件的单测可本地跑，完整集成测试需要四件套 |

本次实际验证：`start-all.bat` 能拉起 `3000` / `8101`；首页显示 37 个题库、1654 道题；登录、注册、标题栏 logo 正常；墨师停靠、点击弹跳并打开 AI 面板；`/api/question/ai/explain` 返回 `provider=gemini`、`modelCode=qwen-plus`。

## 待完成 / 优化

1. **完整模式复验**：启动 Docker Desktop 后执行 `docker compose up -d mysql redis elasticsearch rabbitmq`（或 `start-all.bat -Full`），再跑 `FullSyncQuestionToEsTest` 把存量题目灌进 ES；当前核心模式没有 ES 搜索和 MQ 同步。
2. **AI Key 管理**：现在从本机 CSV 读取，适合本地开发；部署时改成环境变量或密钥管理，禁止把 Key 写进仓库和镜像。
3. **AI 讲解缓存隔离**：讲解缓存 TTL 为 6 小时；实测从 mock 切到真实模型后，已缓存的题目（如 questionId=1）仍返回 mock 结果。建议把 `provider` / `model` 纳入缓存 key，或在切换时清理旧缓存。
4. **后端离线兜底**：前端 `layout.tsx` 的 `doInitLoginUser` 没有 `catch`，后端未启动时 Next dev 会弹 `Unhandled Runtime Error`；建议加 `try/catch` 并展示降级提示。
5. **favicon 16px 细节**：带帽版在 16px 下细节偏小；如果觉得糊，可以只把 favicon 换回无帽版，标题栏继续用带帽版。
6. **UI 自动化测试**：墨师交互、主题、logo 目前主要靠手测；可补 Playwright 用例覆盖停靠、弹跳、面板开关、登录页 logo。
7. **生产部署**：HTTPS、同域 Nginx 反代 `/api`、Cookie SameSite、密钥与日志脱敏需要在真实域名下再走一遍。

### 项目三大阶段

该项目业务场景主流、优化点和技术亮点多，为了帮大家循序渐进地学习，鱼皮将项目设计为 3 个阶段，通俗易懂：

1）第一阶段，开发基础的刷题平台，带大家熟悉项目开发流程，实战 Next.js 服务端渲染 + Spring Boot 应用的快速开发。

![](https://pic.yupi.icu/1285/202409291632262.PNG)

2）第二阶段，对项目功能进行扩展，精选 4 个真实业务场景，实战企业主流后端技术如 Redis 缓存和高级数据结构、Elasticsearch 搜索引擎、Druid 连接池、并发编程、热 key 探测的应用。

![](https://pic.yupi.icu/1285/202409291631905.PNG)

3）第三阶段，对项目安全性进行优化，比如基于 Sentinel 进行网站流量控制和熔断、基于 Nacos 实现动态的 IP 黑白名单、基于 Sa-Token 实现同端登录冲突检测、基于 Redis 实现分级反爬虫策略等。最终将项目上线并保证可用性。

![](https://pic.yupi.icu/1285/202409291632109.PNG)



### 项目展示

本项目涉及 10 多个页面手把手从 0 带做，分量十足，而且采用服务端渲染技术实现！前面已经展示部分页面。

题目搜索页面：

![](https://pic.yupi.icu/1285/202409291632524.png)

题库详情页面：

![](https://pic.yupi.icu/1285/202409291633147.png)

题目管理页面，涉及批量操作和动态弹窗的开发：

![](https://pic.yupi.icu/1285/202409291634296.png)

本项目架构设计图（自己按请求链路重画的 8 层分层图，含观测面；PlantUML 源码在 `docs/architecture/`）：

![运行时分层架构](docs/architecture/architecture.png)

> 灰底 `<<未落地>>` 的框是我设计但还没写的能力（Nginx 反代、MDC traceId、Actuator + Micrometer、Grafana 告警），
> 画进图里是为了把缺口摊开讲，不当已实现来用。
> 高并发 / 高可用各项优化的**问题 → 做法 → 实测数字 → 代价**，以及我认为这套设计里站不住的地方，
> 集中在 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

## 快速启动

> 当前这台机器没有启动 Docker Desktop，MySQL/Redis 是本机原生服务，ES/RabbitMQ 未启动。
> 直接双击根目录 `start-all.bat` 会走核心模式；下面是从零拉起完整依赖的流程。

### 1）一键拉起依赖（MySQL + Redis + Elasticsearch + RabbitMQ）

```bash
docker compose up -d mysql redis elasticsearch rabbitmq
docker compose ps    # 4 个依赖都变成 healthy 再继续
```

MySQL 首次启动会自动执行 `mianshiya-next-backend/sql/` 下的建表和示例数据脚本，起来就是 20 个题库、77 道题。当前本机库已有额外数据，首页显示 37 个题库 / 1654 道题，以实际为准。

端口与应用配置（`mianshiya-next-backend/src/main/resources/application.yml`）保持一致：

| 服务 | 端口 | 用途 |
| --- | --- | --- |
| MySQL | 3308 | 业务库 `mianshiya`，含 ES 同步水位线表 |
| Redis | 6379 | 两级缓存的 L2、签到 BitMap、Redisson 分布式锁 |
| Elasticsearch | 9200 | 题目检索，索引由应用按 `@Document` 自动创建，自带 IK 中文分词 |
| RabbitMQ | 5672 / 15672 | 题目变更事件同步 ES，管理台 guest/guest |

- 本机已经装了 MySQL(3308) 或 Redis(6379) 会端口冲突，只起缺的服务：`docker compose up -d elasticsearch rabbitmq`
- 想换端口：`MYSQL_PORT=3307 REDIS_PORT=6380 docker compose up -d`，同时改 application.yml
- 国内直连 Docker Hub 超时，compose 默认走公共 pull-through 镜像站；网络通畅可切回官方仓库：`DOCKER_MIRROR= docker compose up -d`
- ES 镜像是在官方 7.17.9 上套一层 `docker/elasticsearch/Dockerfile` 装 IK，首次拉起会先 build。分词器写进索引 mapping，改了必须删索引重灌：`curl -XDELETE localhost:9200/question` 后重跑全量同步

### 2）启动后端

```bash
cd mianshiya-next-backend
./mvnw spring-boot:run        # Windows：mvnw.cmd spring-boot:run
```

接口文档 http://localhost:8101/api/doc.html

当前机器没有 ES/RabbitMQ 时，手工启动需要切到核心模式：

```powershell
cd mianshiya-next-backend
$env:SPRING_AUTOCONFIGURE_EXCLUDE="com.alibaba.cloud.sentinel.custom.SentinelAutoConfiguration,org.springframework.boot.autoconfigure.data.elasticsearch.ElasticsearchRepositoriesAutoConfiguration"
$env:SPRING_RABBITMQ_HOST="false"
.\mvnw.cmd spring-boot:run
```

真实 AI 由一键脚本注入 `AI_PROVIDER=gemini`、`AI_MODEL=qwen-plus`、`AI_BASE_URL`、`GEMINI_API_KEY` 等变量；手工启动想接真实模型时，按「当前环境与一键启动」里的变量自行设置。

### 3）启动前端

```bash
cd mianshiya-next-frontend
npm install
npm run dev -- -p 3000
```

一键脚本固定使用 http://localhost:3000；手工执行 `npm run dev` 时端口被占用，Next.js 可能自动切到 3001，以启动日志为准。

> **dev 模式下动态详情页可能整页 500（Jest worker / EPIPE）**：`/bank/[id]`、`/question/[id]` 这类动态段
> 在 Next 14 的 dev 服务里会被 fork 一个 `getStaticPathsWorker` 子进程去算静态参数，子进程起不来时
> 整个路由直接 500，日志里只有 `WorkerError`，没有子进程自己的堆栈。实测与 `.next` 缓存、`"use server"`
> 无关（清缓存、重启、移除指令后仍复现），生产模式不受影响。本机可用：
>
> ```bash
> npm run build && npx next start -p 3000    # 构建产物里动态路由标记为 ƒ，运行时不再 fork 该 worker
> ```
>
> 页面响应从 dev 的 2~4s 降到 0.05~0.6s，演示用这个模式更接近真实部署形态。
>
> **为什么三个详情页保留 `force-dynamic`，不改 `revalidate = 60`**：技术上前端 ISR 是安全的 —— 三个页面都没有
> `next/headers` / `cookies()`，`PracticeControls`、`QuestionCard` 是客户端组件（`"use client"`），用户态走 Redux，
> 所以 SSR 出来的 HTML 不含任何用户相关内容，不存在「把 A 的页面缓存给 B」的风险。拦下来的是业务语义：
> 后端为题库详情做了版本号失效 + `cache:l1:evict` 广播，编辑题库 / 增删题目是**秒级**可见（见第 5 节），
> 而 60s ISR 等于在最前面再压一层**无法主动失效**的缓存 —— 管理员改完标题点进详情页还是旧的，
> 正好和这个项目要讲的「数据一变就失效」相反。判据是：详情页是面试里演示失效链路的入口，不是能扔上 CDN 的静态内容；
> 且后端热读已经 ~30ms，前端 ISR 省下的只是一次进程内请求。真要上 ISR，得先把管理端写入接到
> `revalidatePath` / `revalidateTag`，那是另一件事。
>
> 顺带一个不对称点：构建产物里 `/banks` 是 `○ (Static)`（构建期预渲染，题库列表会冻结在构建那一刻），
> `/questions` 是 `ƒ`。要列表也实时，给它加同样的 `force-dynamic` 即可，本轮没动。

### 4）把存量题目灌进 ES

搜索接口默认走 ES、ES 不可用时自动降级到数据库，所以 ES 里得有数据：

- 跑一次测试即可：`./mvnw test -Dtest=FullSyncQuestionToEsTest`
- 或者取消 `job/once/FullSyncQuestionToEs.java` 上 `@Component` 的注释，启动后端一次，跑完记得注释回去

同步与一致性链路有四条，互为补充：

| 通道 | 触发方式 | 作用 |
| --- | --- | --- |
| 全量 | `FullSyncQuestionToEs` | 首次建索引 / 重建索引 |
| 事件 | RabbitMQ（写事务提交后投递 questionId） | 实时增量，消费端回查 MySQL 保证拿到最新值；同时清题目详情缓存 |
| 兜底 | `IncSyncQuestionToEs` 定时任务（`es_sync_watermark` 水位线） | 补丢消息、死信未处理、ES 停机期间的变更 |
| 对账 | `QuestionReconciliationJob` 定时全量比对 | 以 MySQL 为准修 ES（缺文档 / 版本陈旧 / 多余文档），并清掉比库旧的详情缓存；修复直投同步队列，任务自己不碰 ES |

兜底与对账任务默认注释掉 `@Component`（避免本地跑测试时被调度），需要时取消注释即可开启。

验证：

```bash
curl http://localhost:9200/question/_count        # 应等于题目总数
curl -s -u guest:guest http://localhost:15672/api/queues/%2F   # 两个同步队列都应无积压
```

端到端测试：`./mvnw test -Dtest=QuestionSyncMqTest`（覆盖新增、改名、逻辑删除镜像到 ES，以及消息重放不产生额外文档）

### 5）题库详情多级缓存

被读得最多的是题库详情（`GET /api/questionBank/get/vo`）：一次请求要把题库、题目列表、出题人拼起来，不缓存时打 6 条 SQL。
`cache/MultiLevelCache` 给题库详情和题目详情加了 Caffeine 本地缓存（L1，只装判热的 key）+ Redis（L2，存纯 JSON 字符串）两级缓存，
参数在 `application.yml` 的 `cache.multi-level`：

| 参数 | 默认 | 作用 |
| --- | --- | --- |
| `l1-max-size` / `l1-ttl-seconds` | 2048 / 10s | 本地缓存容量与 TTL；TTL 刻意取短，用来兜住失效广播丢失的极端情况 |
| `hot-threshold` / `hot-window-seconds` | 20 / 10s | 判热阈值：进程内滑动窗口计数，达标的 key 才升级到 L1 |
| `null-ttl-seconds` | 60s | 查不到的 id 写入 `__NULL__` 占位，挡住反复探测同一个不存在 id 的穿透流量 |
| `ttl-jitter-seconds` | 300s | L2 过期时间叠加随机抖动，避免同批 key 同一秒集体失效造成雪崩 |
| `lock-lease-seconds` / `lock-retry-times` | 30 / 40 | 未命中时用 Redisson 锁单飞回源，没抢到锁的线程最多等 40 × 50ms 再读 L2，防击穿 |

失效链路：题目内容变更、题目增删、题库编辑 / 删除都会作废缓存。题库详情有「是否带题目列表 × 分页参数」多种缓存变体，
没法枚举删干净，所以 key 里带版本号（`questionBank:detail:{id}:v{version}:...`）——数据一变就 `INCR` 版本，
旧 key 整体失去引用、等自己的 TTL 回收；同时经 `cache:l1:evict` 频道广播，让各实例清掉自己的 L1。

没有启用京东 hotkey：它要额外部署 etcd + hotkey-worker 两个组件才能把判定结果推回客户端，代价大于单机判热损失的精度，
而多实例各自判热的结果本来就是每台机器缓存自己最热的那批 key。

验证（本机实测：冷读约 170ms / 6 条 SQL，热读约 30ms / 0 条 SQL，两次响应体一致）：

```bash
curl -s -o /dev/null -w "cold=%{time_total}s\n" "http://localhost:8101/api/questionBank/get/vo?id=1&needQueryQuestionList=true&pageSize=200"
curl -s -o /dev/null -w "warm=%{time_total}s\n" "http://localhost:8101/api/questionBank/get/vo?id=1&needQueryQuestionList=true&pageSize=200"
redis-cli -n 1 keys 'questionBank:detail*'      # 每个「版本 + 分页参数」组合一个 key，值是纯 JSON
```

测试：`./mvnw test -Dtest='MultiLevelCacheTest,BankDetailCacheTest'`（覆盖 `Page<QuestionVO>` 的 JSON 往返、空值占位、并发单飞回源、热点升级、TTL 抖动，以及题库 / 关联表 / 题目写入是否真的让缓存失效）

### 6）读路径压测：缓存到底值多少

压测不是给一个「QPS 几万」的数字，而是同一台机器上跑两个构建，看同一个接口的相对差：
基线 = 接入两级缓存之前的 commit（`2356564`，题目详情已有 Redis 缓存、题库详情没有），对比构建 = 当前代码。

```bash
mysql -h127.0.0.1 -P3308 -uroot -p123456 mianshiya < sql/perf_seed.sql   # 5000 道题落在保留 id 段
mianshiya-next-backend/perf/run_perf.sh bank 20 60 cache-on              # 场景 线程数 时长 构建标签
cat mianshiya-next-backend/perf/results/per_label.csv                    # 每轮追加一行，含分位数与计数器增量
```

`run_perf.sh` 每轮先清 Redis L2、等 12s 让 L1 TTL 自然过期，再取压测前后的 `/api/cache/stats` 计数器差值和这一段日志里的 SQL 条数，
所以每轮都是「缓存全空」起步，计数器增量就是这一轮的真实命中情况（基线构建没有该接口，对应列留空）。
JMeter 计划里所有线程组默认 0 线程，由脚本按场景传参；判定成功看的是响应体里的业务 code，不是 HTTP 200（限流、降级、空值占位都是 200）。

场景（20 个题库 × 250 题，`pageSize=200` 的重读接口；本机单实例，客户端与服务端同机）：

| 场景 | 构建 | 请求数 | QPS | avg / p95 / p99 (ms) | SQL | 说明 |
| --- | --- | --- | --- | --- | --- | --- |
| 题库详情 20 线程 60s | 基线 | 4,290 | 71.5 | 267 / 338 / 400 | 25,740 | 6 条 SQL / 请求，DB 是瓶颈 |
| 题库详情 20 线程 60s | 两级缓存 | 171,247 | 2,857 | 6.0 / 9 / 11 | 120 | 命中率 99.99%，L1 挡掉 170,690 次、只回源 20 次 |
| 混合（题库详情 + 题目详情 + ES 搜索）各 10 线程 60s | 基线 | 51,125 | 852 | 22.5 / 32 / 37 | 66,653 | 每请求 1.30 条 SQL |
| 混合 各 10 线程 60s | 两级缓存 | 148,943 | 2,487 | 10.4 / 18 / 24 | 99,095 | 每请求 0.67 条 SQL；题目详情随机 5000 个 id，多数只升到 L2（L1 54,450 / L2 49,966 / 回源 5,020） |
| 不存在的题库 id 20 线程 30s | 基线 | 73,224 | 2,447 | 7.4 / 10 / 12 | 73,224 | 每次探测都打到 MySQL |
| 不存在的题库 id 20 线程 30s | 两级缓存 | 84,327 | 2,819 | 6.4 / 10 / 12 | 50 | 50 个 id 各回源一次，其余全部命中 `__NULL__` 占位 |
| 题目分页 10 线程 60s（Sentinel 热点参数限流） | 基线 / 两级缓存 | 585,779 / 588,556 | 9,776 / 9,825 | 0.9 / 1 / 2 | 240 / 240 | 两个构建一致：60 次/分钟配额之外的 99.99% 直接被拒，平均 0.9ms 返回 |

结论与代价：
- 缓存的收益是「按访问模式」分布的——题库详情这种少数热点被反复读，QPS 提升约 40 倍、RT 降到 1/44、SQL 从 25,740 降到 120；
  而随机读 5000 个 id 时 L1 基本兜不住，主要靠 L2，提升就只有 2~3 倍。判热阈值决定这个分布，不是「上了多级缓存就全面提速」。
- 空值占位对响应时间几乎没影响（主键查询本来就快），它省的是数据库的无效查询：73,224 → 50。
- 熔断规则（RT > 3s）本轮全程未触发，最快样本的 max 是 555ms，降级返回空 data 的分支没有被压到。
- 这组数是同机相对对比，不是容量结论：压测客户端、后端、MySQL（共享开发库）、ES/RabbitMQ（Docker）都在一台机器上，
  换到多实例或独立 DB 后绝对值没有参考意义，可比的是同一环境下两个构建之间的差。

### 7）容器化部署：一条命令起整套系统

改之前仓库里只有依赖的 compose：后端 Dockerfile 是课程模板残留 —— `COPY` 只带了 pom 和 src，漏了 `lib/hotkey-client-*.jar`
（pom 里它是 system scope 依赖，缺文件 Maven 直接解析失败），而 `CMD` 里切的是 `prod` profile，prod 配置又把库地址写死成
`localhost:3306` —— 容器里的 localhost 是容器自己，等于这份配置在任何地方都跑不通；前端根本没有镜像。

现在的设计：

- **配置外部化**：`application.yml` 里数据库 / Redis / ES / RabbitMQ / Sentinel Dashboard / 服务端口 / Druid 白名单全部写成
  `${环境变量:默认值}`。本地不注入时默认值就是原来的地址，dev 流程零改动；容器里注入服务名即可，不用再改配置文件。
  `application-prod.yml` 里重复的硬编码地址删掉了，只留生产特有的东西（关 SQL 日志、关 Druid 监控台、文档页鉴权）。
- **后端镜像**：多阶段。构建层 `maven:3.9-eclipse-temurin-11` + 阿里云 Maven 源，依赖仓库用 BuildKit 缓存挂载复用
  （没用 `dependency:go-offline` 预热层：当时 pom 里还有一个 system scope 的本地 jar，会被它当成要下载的 artifact，直接失败；
  那把死依赖后来整个删了，见第 8 节）；
  运行层 `temurin:11-jre` 只带 jar，非 root 用户跑、`HEALTHCHECK` 探未登录接口、`exec java` 让 JVM 成为 PID 1
  配合 `server.shutdown=graceful`（+ 10s 超时）把在途请求处理完再退出，实测 `docker stop` 1.3s 内退出（143）；
  堆上限 `-XX:MaxRAMPercentage=75`，改 memory limit 不用重新构建镜像。
  两个坑：Maven 的 settings 必须放在 `/root/.m2` 之外（缓存挂载会把它盖掉，镜像源静默失效）；
  Sentinel 默认把日志写到 `${user.home}/logs/csp`，而非 root 用户是 `--no-create-home` 建的，目录建不出来 → 应用启动即失败，
  所以镜像里预建 `/app/logs/csp` 并用 `-Dcsp.sentinel.log.dir` 指过去。
- **前端镜像**：多阶段。`npm ci`（npmmirror）→ `next build` → 运行层只带 standalone 的 `server.js` + `.next/static` + `public`。
- **SSR 和浏览器分开寻址**：Next 的 SSR 在 Node 进程里发请求，浏览器在用户机器上发请求，一个 baseURL 满足不了两种位置。
  `src/libs/request.ts` 改成 SSR 读 `API_BASE_URL`（运行时注入，compose 里写 `http://backend:8101`），
  浏览器读 `NEXT_PUBLIC_API_BASE_URL`（**构建时内联**，换域名必须重新 build 镜像，运行时 `-e` 不生效）。
- **compose 编排**：新增 `backend` / `frontend` 两个服务，依赖用 `depends_on: condition: service_healthy` 卡住启动顺序，
  服务之间全部走 compose 内部网络的服务名，跟宿主机把端口映射到哪无关。

```bash
docker compose up -d --build              # 整套系统：4 个依赖 + 后端 + 前端
docker compose ps                         # backend/frontend 变 healthy 即就绪
# 本机 3308 / 6379 / 8101 / 3001 已被原生服务占用时，换宿主端口：
MYSQL_PORT=3399 REDIS_PORT=6380 BACKEND_HOST_PORT=8201 FRONTEND_HOST_PORT=3002 docker compose up -d --build
```

前端 http://localhost:3001，接口 http://localhost:8101/api。注意几点：

- 整套系统第一次拉起的是全新 MySQL 卷（自动跑 `sql/` 里的建表 + 示例数据），ES 里还没有对应数据，搜索要按上面第 4 步再灌一次。
  建库这一步踩过一个坑：镜像不带 locale，初始化脚本用的 mysql 客户端把 UTF-8 种子按 latin1 解释，中文进库就成了双重编码，
  页面全花；compose 里给 mysql 加了 `LANG: C.UTF-8`。**修复只在卷为空时生效**，如果本地已经有一份乱码卷，得删掉卷重新初始化（会丢卷里的数据，动手前确认）。
- 实测过的一条链路：`docker compose ps` 里 mysql/redis/es/rabbit 先 healthy，backend 才起来并转 healthy，前端再起来；
  `curl :3001/` 拿到的首页 HTML 里已经带着 20 个题库、77 道题（SSR 走 `http://backend:8101`），
  而页面引用的 JS chunk 里内联的是 `http://localhost:8101`（浏览器走构建时地址）—— 两套地址各走各的。
- Sentinel 规则文件落在容器内 `/app/sentinel`，compose 给它挂了命名卷，Dashboard 上改的规则才能活过容器重建；不挂卷就退化成每次都用代码里的默认规则。
- Druid 监控台在 `prod` profile 下默认关闭；要看监控，显式打开 `spring.datasource.druid.stat-view-servlet.enabled` 并配好 `DRUID_ALLOW`。
- 浏览器跨源带 Cookie 受 SameSite 限制，localhost 之间是同站所以能过；真实部署要在同一域名下用 Nginx 反代 `/api`，而不是把前端页面和 `http://其他域名:8101` 拼在一起。

### 8）CI

`.github/workflows/ci.yml` 三个 job：后端编译打包 + 跑不依赖中间件的单测、前端 ESLint + Next 构建（内置 tsc 类型检查）、两个镜像的构建。
26 个测试类里 15 个是 `@SpringBootTest`，起来就要四件套全连通，其中全量同步 / ES 搜索 / OSS 上传本质是「带着环境做验证」，
不适合无人值守跑 —— 所以流水线只跑其中不依赖中间件的十二个（规则文件持久化、客户端 IP 识别、黑名单拦截、黑名单重建、布隆尺寸、可信来源白名单、AI 提示词装配、AI 本地 Mock 生成、流式切块、AI 降级回落题解、密码散列契约、Gemini provider 装配/解析/重试判定，共 43 个用例），
其余留给本地，宁可少跑也不要一个常年红的 CI。

镜像 job 在境外 runner 上会把基础镜像和仓库源覆盖回官方地址（Dockerfile 里的默认值是给国内本地构建用的镜像站），
并用 `cache-from/to: type=gha` 缓存层，否则每次 PR 都重新下载几百个 jar。

第一次推送后 CI 直接红了两个 job（后端编译打包、镜像构建），前端是绿的 —— 同一个原因：pom 里有一把 `system` scope 的本地 jar
（`lib/hotkey-client-0.0.4-SNAPSHOT.jar`，21MB）。它被 `mianshiya-next-backend/.gitignore` 的 `*.jar` 规则挡在仓库外，
只有原始项目作者那台机器上有这个文件，所以「编译能过」一直是我本机的错觉。后端 job 报
`Could not find artifact ... at specified path`、镜像 job 报 `COPY lib ./lib → "/lib": not found`，都是它。
没有把二进制提交进仓库：唯一引用它的 `config/HotKeyConfig` 连 `@Configuration` 都是注释掉的，`initHotkey()` 永不会执行，
判热早就由 `cache/MultiLevelCache` 在进程内做了。于是删的是这五件 —— pom 里的依赖、pom 打包配置里那句为此而开的
`includeSystemScope`、那个死配置类、`application.yml` 的 `hotkey:` 段、Dockerfile 的 `COPY lib` —— 远端和本地从此走同一条依赖树。

命令都在本地验证过：`mvn -B -DskipTests package` 出包成功、
`mvn -B test -Dtest="SentinelRulesManagerTest,ClientIpResolverTest,BlackIpFilterTest,IpBlacklistTest,IpBloomFilterTest,IpWhitelistTest,AiPromptFactoryTest,MockAiProviderTest,AiStreamChunkerTest,QuestionAiFallbackTest,PasswordUtilsTest,GeminiAiProviderTest"` 43 个用例全绿（26 个测试类里不依赖中间件的十二个）、
`npm run lint` 通过；`npm run build` 和两个镜像都在各自的 Dockerfile 里真跑成功过（前端镜像的构建层就是这条命令）。

### 9）动态 IP 黑白名单：封一个爬虫不用重新发布

业务场景是爬虫在抓题目列表。改之前有两处失效：一是名单写死在 `application.yml`，从发现到生效要走一次重启；
二是模板里的 IP 识别读 `X-Forwarded-For` 的第一段，而这一段是请求方自己写的 —— 被拉黑的人加一行
`X-Forwarded-For: 1.2.3.4` 就伪装成了任意 IP，黑名单和按 IP 的热点参数限流同时失效，防线的门开在了攻击者手里。

现在拆成四层，各自能单独测：

| 层 | 文件 | 作用 |
| --- | --- | --- |
| 识别 | `utils/ClientIpResolver` | 只在直连对端是可信代理时才采信 XFF，且取最后一段 |
| 名单 | `blackfilter/IpBlacklist` + `IpBloomFilter` | 布隆前置 + 精确集合复核，整桶重建 |
| 拦截 | `blackfilter/BlackIpFilter`（`BlackIpFilterConfig` 用 `FilterRegistrationBean` 注册） | 命中直接 403 + 业务码 `40300` |
| 下发 | `blackfilter/NacosListener` | `@ConditionalOnProperty` 装配，监听配置变更重建名单 |

关键设计与代价：

- **可信代理模型**：`trusted-proxies` 为空（本机开发、容器直连）时一律用 `getRemoteAddr()`；同机 Nginx 反代填
  `CLIENT_TRUSTED_PROXIES=127.0.0.1`，此时才取 XFF 的**最后一段** —— Nginx 的 `proxy_add_x_forwarded_for`
  把它实际看到的连接来源追加在末尾，前面几段都可能伪造，最后一段伪造不了。整串找不到合法 IP 就退回对端地址，
  不拿脏值当名单 key。IPv6 只按字符集过滤、不展开校验。
- **布隆只做「一定不在就直接放行」**：说「可能有」之后再查精确 `HashSet`。单看布隆就是误封（它有误判率），
  而复核之后误判只多花一次集合查询，所以 `bloom-fpp` 可以放心用 3% 换小内存。
- **删除靠整桶重建**：布隆不支持删除，移出名单只能换新桶。每次重建同时换一对 `(布隆, 集合)` 引用，
  读侧看到的永远是成对的快照 —— 否则会读到「新布隆 + 旧集合」这种组合，复核把刚封的人放出去。
- **布隆是自己写的**：hutool 的 `BitMapBloomFilter(capacity)` 实测每 1 个 capacity 单位约吃 1MB 堆，
  4000 就 OOM，模板里默认的 958506 直接抛 `NegativeArraySizeException` —— 意味着「往配置中心下发一份名单」
  就能把服务打挂，一次配置变更引发故障。`IpBloomFilter` 按名单真实条数反推
  `m = ⌈-n·ln(p)/(ln2)²⌉`、`k = round(m/n·ln2)`：1000 条 → 7299 bit / 5 个哈希，50000 条 → 364,923 bit（约 45KB）/ 5 个哈希，
  整桶重建（建位图 + 全部写入）实测 11ms；同样 50000 条规模、5 万次非成员探测的实测误判率 3.07%（目标 3%）。
  这里踩过一个坑：步长取偶数时，哈希对 2 的幂取模会聚簇到少数几个 bit，误判率飙升，改成 `hash | 1L` 取奇数步长后才对上理论值。
- **Nacos 挂不影响进程**：`getConfigAndSignListener` 一步完成「首拉 + 挂监听」，避免拉到旧值和订阅前恰好变更之间的窗口；
  启动那一刻拉不到就记 error 并沿用本地兜底名单。发布时最容易踩的是**把「没拿到配置」当成「名单为空」**：
  Nacos 没起来或 dataId 不存在时 `getConfig` 返回的就是 null，此时整桶重建等于把刚封的人当场全放出来。
  现在的语义是 null / 空白 / 解析失败 / 配置里没有 `blackIpList` 字段一律**保留当前名单**，
  只有显式写 `blackIpList: []` 才算有意清空。
- **可信来源白名单**（`blackfilter/IpWhitelist`，`WHITELIST_IPS`）：压测机自己就在按 IP 的热点参数限流里，
  单 IP 每分钟 60 次，上面第 6 节「题目分页」场景 99.99% 的请求被自己的限流挡在门外，测到的数字和被测系统的容量无关。
  命中白名单就跳过 `SphU.entry`。边界很清楚：**只放松限流，不放松黑名单**，同一个人同时在两个名单里仍然 403，封禁优先；
  白名单不进配置中心、也不做布隆前置 —— 它要的是「一个都不能漏放」，多一次近似判定都是风险。

```bash
# 不接配置中心：环境变量逗号分隔注入兜底名单（本机直连的对端就是 127.0.0.1）
BLACKLIST_IPS=127.0.0.1,203.0.113.66 ./mvnw.cmd spring-boot:run   # 日志：IP 黑名单重建完成：2 条
curl -s -w "\nHTTP=%{http_code}\n" "http://127.0.0.1:8101/api/questionBank/get/vo?id=1"
# {"code":40300,"message":"IP 在黑名单中，禁止访问"} HTTP=403

# 接配置中心：先起 Nacos（默认编排不含它），再打开开关
docker compose --profile nacos up -d nacos
BLACKLIST_NACOS_ENABLED=true ./mvnw.cmd spring-boot:run
# 控制台编辑 dataId=mianshiya / group=DEFAULT_GROUP 的 blackIpList 并点发布，无需重启
```

名单是按文本精确匹配的，所以 `::1` 和 `127.0.0.1` 是两个不同的 key。本机用 `curl http://localhost:...` 验证时会发现「明明拉黑了还是 200」，
其实是 localhost 先解析到了 IPv6 回环，对端地址根本不是名单里那一条 —— 测试要写死 `127.0.0.1`，真实封禁要考虑某个爬虫出口同时有 v4 和 v6。

实测：控制台点发布 → 接口开始返回 403 是 559ms，清空名单 → 恢复 200 是 132ms（2.x 走 gRPC 长连接推送，不是 30s 轮询）；
Nacos 停掉后重启应用，日志显示沿用本地 2 条名单并且照样 403；80 次快速请求打限流接口，
`WHITELIST_IPS` 为空时结果分布是 `{成功 59, 被限流 21}`，填 `127.0.0.1` 后是 `{成功 80}`，
再把同一个 IP 同时加进黑名单，立刻变回 `{"code":40300} HTTP=403`。

一个环境坑记录一下：`./mvnw spring-boot:run -Dspring-boot.run.arguments=--server.port=8199,--mianshiya.blacklist.ips[0]=...`
里的整串没有被按逗号切开，而是当成**一个** program argument 传进去，报错是 `Failed to bind properties under 'server.port'`，
看着像配置写错，其实是传参方式不对；要用 `-Dspring-boot.run.jvmArguments="-Dk=v -Dk2=v2"`（空格分隔系统属性）或者直接给环境变量。

测试：`./mvnw test -Dtest="ClientIpResolverTest,BlackIpFilterTest,IpBlacklistTest,IpBloomFilterTest,IpWhitelistTest"`
（覆盖 XFF 伪造不被采信、布隆假阴性为零且误判率贴目标、误判不变成误封、50000 条重建不炸、
移出名单一定生效、四种「配置异常」都保留现有名单、白名单精确匹配不做前缀匹配）

### 10）密码存储：全局盐 MD5 → BCrypt 随机盐 + 存量渐进迁移

模板的密码存法是 `MD5("leisure" + 明文)`：一个全局盐套所有用户，同密码同密文，
字典攻击算一次能整表比对。修的时候还挖出一个更隐蔽的 bug：种子账号的密文是按上游模板的盐
`"yupi"` 生成的，品牌改名把代码里的盐换成了 `"leisure"`，导致演示账号从第一天起就登不进来
（老登录把密文放进 WHERE，盐对不上就是查不到人）。

方案：
- 新密码一律 BCrypt（`cn.hutool.crypto.digest.BCrypt`，复用已有 hutool 依赖不新增）：随机盐内嵌在密文里，同一明文两次注册密文不同。
- 登录改成「先按账号查人、再验密」：库里同时存在 BCrypt 和存量 MD5 两种密文格式，不能再拿密文当查询条件；账号不存在与密码错误回同一个提示。
- 存量渐进迁移：MD5 校验通过说明拿到了正确明文，就地把 BCrypt(明文) 写回该用户（`updateById` 只带 id+password 两个字段），不强制全员重置、不需要批量重刷脚本；下次登录直接走 BCrypt 路径，不会重复迁移。
- 库里存了形似 BCrypt 但内容非法的串时，`checkpw` 会抛 `IllegalArgumentException` / `StringIndexOutOfBoundsException`，统一按校验失败处理（fail closed），不给人 500。

实测（本机全栈端到端，临时账号跑完即删）：注册后落库 `$2a$10$...` → 把该账号密文手动换回存量 MD5 → 登录成功且密文就地变成 BCrypt → 二次登录成功且密文不变（未重复迁移）→ 错误密码被拒。
种子数据与活库都已改回正确的 `MD5("leisure"+"12345678")`，演示账号恢复可登录，首次登录即看到迁移效果。

测试：`./mvnw test -Dtest="PasswordUtilsTest"`（4 个用例钉三条契约：BCrypt 随机盐可校验、存量 MD5 仍能登录且被判为需迁移、非法/空密文安全失败；其中盐值用重算 MD5 的方式钉死，防止再出「改了盐没同步种子」）。

### 11）AI 讲解质量评测：先给打分器做体检，再谈模型好不好

讲解链路（SSE 流式 + 落库缓存 + 熔断降级）搭好后，「生成得好不好」一直是拍脑袋。
更麻烦的是它有个具体的反例：线上跑的是 Mock 模板，81 毫秒出结果；接真实模型要 34.8 秒、
还要花钱——那到底值不值？没有评测就只能各说各话。

做法（`mianshiya-next-backend/perf/ai/ai_quality_eval.py`，纯规则打分，不接付费评测平台）：
- 5 维 100 分：结构合规 20（三节标题齐不齐）、要点数 10（提示词要求 5 条以内）、术语覆盖 30、不重复原文 20、成本 20。
- 术语覆盖用两个口径：题面+题解里抽 ASCII 技术词（权重 0.7）加中文 bigram（0.3），只保证「在讲这道题」，不判对错。
- 不重复原文拿题库自带题解做 4-gram 重合率，专门抓「把题解抄一遍冒充讲解」。
- 三条基线对比：Mock 输出（线上现状）、题库自带题解（熔断降级时给用户的内容）、真实模型输出。
- 先量输入侧再谈输出质量：77 题的题面/题解长度分布和术语密度决定了「术语覆盖」能抽多少词；打分器的提示词口径与 `AiPromptFactory` 逐字对齐（单字段 2000 字截断，只喂 title/tags/answer/answerAnalysis），否则评的和线上跑的不是同一件事。
- 真实模型只从环境变量读密钥（`AI_REAL_API_KEY`），不落盘、不进日志；每轮样本用 `AI_REAL_JSON` 分文件保存，换模型重跑不覆盖上一轮。

**最大的收获是打分器自己有 bug，而且比模型质量更值得讲。** 第一轮结论是
Mock 75.0 > 真实模型 68.9 > 题解 59.7，读起来像「真实模型还不如模板」——这是假的。三个打分器 bug：
1. 要点只认 `-` 不认 `1.`。真实模型默认吐编号列表，要点数被整批判成 0。
2. 没把 `finish_reason` 当回事。思考 token 会吃掉 `max_tokens` 却不计入 `completion_tokens`
   （实测 `completion_tokens=3` 但 `finish_reason=length`），输出被截断还按完整内容打分。
3. 要点条数整篇计数，把「面试追问方向」那 3 条追问也算进了 5 条上限，合规输出被判超纲。

每修一个只改打分器、同一份样本重算，Mock 和题解两条基线一分没动——这是对照实验，
证明改的是打分口径而不是内容。修完排序变成 85.1 > 75.0 > 59.7。

实测（真实模型 `gemini-3.1-flash-lite`，20 题；另外两条是全部 77 题）：

| 内容来源 | 总分均值 | 结构 | 要点数 | 术语覆盖 | 不重复原文 | 题面术语命中率 | 与题解 4-gram 重合率 | 单次耗时 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Mock 模板（线上现状） | 75.0 | 20.0 | 10.0 | 5.0 | 20.0 | 13.0% | 1.0% | 均值 81ms |
| 题库自带题解（降级内容） | 59.7 | 15.3 | 0.0 | 20.9 | 3.5 | 89.1% | 91.2% | — |
| 真实模型 flash-lite | 85.1 | 20.0 | 10.0 | 15.1 | 20.0 | 55.6% | 2.7% | 均值 34.8s / 中位 24.9s / 最坏 96.7s |

- 真实模型确实在**重新解释**而不是抄题解：与题解重合率 2.7%（题解自己是 91.2%），
  20 题最低 74.1 分，没有一条低于 60；token 开销输入均值 254、输出均值 457，0 条被 `max_tokens` 截断。
- 降级内容（题库题解）40 条低于 60 分，靠「不重复原文」和「要点数」两维被压下去——它就是题解原文。

没修好的地方（这条分数线的边界）：**术语覆盖那一维仍然奖励抄题解**。题解原文命中率 89.1% 拿 20.9 分，
比真实模型的 15.1 还高，只是被别的维度抵消了。所以总分只能当三条来源之间的相对参考，不能当质量结论；
要么给术语覆盖加「重合率高就打折」的闸门，要么换 LLM-as-judge。另外用 3.8-flash 跑时
Google 侧持续 429 / 503，脚本加了 4 次线性退避（10s/20s/30s）仍然只捞回 1 题，统计量最后用 lite 模型拿。

评测反过来挖出两个线上真缺陷，都已修掉：
- 默认 provider 就是 mock（`AI_PROVIDER:mock`），但前端卡片只把 `mock / question.answer`
  显示成一个灰色标签，和真实 provider 的展示一模一样，用户会当成 AI 讲解去背。
  现在 mock 走 warning 标签，明写「本地模板占位内容，未接真实模型」。
- 提示词要求模型固定输出「一句话结论 / 要点展开 / 面试追问方向」三节，熔断降级内容却只是把题解原文
  平铺拼接，降级态结构分归零、和正常态渲染对不上。`buildStaticAnswer` 改成同一套三节骨架
  （题解按标点切句，首句当结论、后面最多 5 条要点），追问方向一节不编内容，
  显式写「降级内容来自题库自带题解，不含追问」——降级不能伪装成模型输出。

复现：`python ai_quality_eval.py corpus|collect|real|score`（`collect` 走线上生成链路，需要后端起在 8101，
`real` 需要 `AI_REAL_API_KEY`）。降级内容的结构契约由 `./mvnw test -Dtest=QuestionAiFallbackTest` 守着，已进 CI。

## 项目收获

本项目基于主流的前端 Next.js 服务端渲染和后端经典技术栈实现。

从这个项目中你可以学到：

- 如何拆解复杂业务，从 0 开始设计实现系统？
- 如何快速构建 Next.js 服务端渲染网站和后端项目？
- 如何用事件驱动 + 水位线兜底 + 定时对账，保证 MySQL / Redis / ES 多存储一致？
- 如何用 JMeter 做同机 A/B 压测，用 P99 和 SQL 条数而不是「感觉变快了」来证明缓存收益？
- 如何利用 Elasticsearch 实现灵活高效的内容搜索？
- 如何巧用 Redisson 高级数据结构，实现高性能的接口？
- 如何实现流量控制和动态 IP 黑白名单，增强网站安全性？
- 如何实现登录冲突检测和分级反爬虫策略，保护网站内容？
- 如何快速上线项目并增强可用性？

此外，还能学会很多作图、思考问题、对比方案的方法，提升排查问题、自主解决 Bug 的能力，成为一个项目负责人。



## 技术选型

### 当前实际版本

| 层 | 技术 | 版本 / 说明 |
| --- | --- | --- |
| 前端框架 | Next.js | 14.2.7（App Router） |
| UI / 状态 | React 18、Ant Design 5.20、Pro Components 2.7、Redux Toolkit 2.2、Axios 1.7 |  |
| 图表 / 编辑器 | ECharts 5.5、Bytemd |  |
| 后端 | Spring Boot 2.7.2、Java 17、Maven Wrapper |  |
| 数据层 | MySQL 8、MyBatis-Plus、Druid、Redis、Redisson、Caffeine |  |
| 搜索 / 消息 | Elasticsearch 7.17.9（IK 中文分词）、RabbitMQ |  |
| 安全 | Sentinel、Sa-Token、BCrypt、自实现布隆过滤器 |  |
| AI | OpenAI 兼容 Chat Completions；当前 `qwen-plus`（阿里云百炼） |  |
| 部署 / CI | Docker Compose、GitHub Actions |  |

### 后端

- Java Spring Boot 框架 + Maven 多模块构建
- MySQL 数据库 + MyBatis-Plus 框架 + MyBatis X
- Redis 分布式缓存（Redisson）
- ⭐️ Redisson 分布式锁（缓存单飞回源、定时任务互斥）+ BitMap（年度刷题打卡位图）
- ⭐️ 自实现 IP 布隆过滤器（按名单条数反推 m/k、双哈希派生、只作前置判定 + 精确集合复核）
- ⭐️ Caffeine + Redis 两级缓存（进程内判热 + 空值占位防穿透 + 锁单飞防击穿 + TTL 抖动防雪崩 + 版本号失效 + pub/sub 广播清 L1）
- ⭐️ Elasticsearch 搜索引擎（IK 中文分词）
- ⭐️ RabbitMQ 事件驱动数据同步（死信队列 + 水位线定时任务兜底）
- ⭐️ Druid 数据库连接池 + 并发编程
- ⭐️ Sa-Token 权限控制（同端登录互斥 + 设备识别）
- ⭐️ BCrypt 密码散列（随机盐内嵌密文；存量全局盐 MD5 用户登录通过校验后就地渐进迁移，不强制重置）
- ⭐️ Sentinel 流量控制（热点参数限流 + 熔断降级，规则文件持久化）
- ⭐️ JMeter 非交互压测（一套计划按属性开关场景 + 按业务 code 判定成功 + 前后计数器差值算命中率）
- ⭐️ 动态 IP 黑白名单（可信代理模型识别真实来源 + 配置中心秒级下发 + 整桶重建解封禁，启停靠配置不靠改代码）
- ⭐️ Redis + Lua 分级反爬虫

### 能力开关

以下能力代码已就绪，但依赖额外中间件，默认关闭（多为注释掉 `@Component` / `@Configuration`，本地无中间件时应用会启动失败；IP 黑名单一项已改成配置开关，见下表）：

| 能力 | 需要补的中间件 | 打开位置 |
| --- | --- | --- |
| ES 兜底同步 / 三端对账定时任务 | 无（仅需避免测试期被调度） | `job/cycle/IncSyncQuestionToEs`、`job/cycle/QuestionReconciliationJob` |
| Nacos 动态 IP 黑名单 | Nacos Server | `docker compose --profile nacos up -d nacos` 起服务，再配 `BLACKLIST_NACOS_ENABLED=true`（`@ConditionalOnProperty`，装配 `blackfilter/NacosListener`）；关闭时用 `BLACKLIST_IPS` / `mianshiya.blacklist.ips` 的本地兜底名单，Nacos 挂了或没部署都不影响进程启动 |



### 前端

- React 18 框架
- ⭐️ Next.js 服务端渲染
- ⭐️ Redux 状态管理
- Ant Design 组件库
- 富文本编辑器组件
- ⭐️ 前端工程化：ESLint + Prettier + TypeScript
- ⭐️ OpenAPI 前端代码生成
- ⭐️ AI 陪练「墨师」：5 状态小水獭、靠边停靠、气泡、点击弹跳
- ⭐️ 蓝白主题 + 带学士帽水獭品牌图标



## 项目大纲

以下只展示了核心内容，项目中还讲解了很多扩展知识。

### 第一阶段：基础面试刷题平台

1. 项目介绍 | 项目背景、核心业务流程
2. 项目介绍 | 项目功能梳理
3. 项目介绍 | 技术选型和架构设计
4. 后端开发 | 需求分析和库表设计
5. 后端开发 | 后端项目初始化
6. 后端开发 | 后端基础功能开发
7. 后端开发 | 后端核心业务流程开发
8. 前端开发 | 前端技术选型（服务端渲染）
9. 前端模板 | 前端初始化和工程化配置
10. 前端模板 | Next.js 开发规范
11. 前端模板 | Next.js 万用模板开发
12. 前端开发 | 基础页面开发（登录注册和管理页面）
13. 前端开发 | 核心页面开发（主页 + 刷题页 + 搜索页）

### 第二阶段：进阶功能扩展

1. 用户功能扩展 | 刷题记录日历
2. 用户功能扩展 | BitMap 及性能优化
3. 用户功能扩展 | 题目分词搜索
4. 用户功能扩展 | Elasticsearch 从入门到实战（有原理讲解）
5. 用户功能扩展 | Elasticsearch 数据同步
6. 管理功能扩展 | 题目批量管理
7. 管理功能扩展 | 批处理操作优化（10 多种方案）
8. 管理功能扩展 | Druid 连接池
9. 管理功能扩展 | 自动缓存热门题库
10. 管理功能扩展 | HotKey 从入门到实战（原课程章节；本项目没保留京东 hotkey 依赖，判热见上文「多级缓存」）

### 第三阶段：企业级优化和上线

1. 流量安全优化 | Sentinel 从入门到实战（有原理讲解）
2. 流量安全优化 | 单接口限流熔断
3. 流量安全优化 | 热点参数限流熔断
4. 流量安全优化 | Sentinel 规则持久化
5. 流量安全优化 | 方案设计（BloomFilter + 配置中心）
6. 流量安全优化 | Nacos 从入门到实战
7. 流量安全优化 | 动态 IP 黑名单
8. 内容安全优化 | Sa-Token 从入门到实战（有原理讲解）
9. 内容安全优化 | 同端登录冲突检测
10. 内容安全优化 | 反爬虫方案设计
11. 内容安全优化 | 基于 Redis 分级反爬虫

