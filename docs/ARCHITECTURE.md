# 架构与高并发 / 高可用优化

> 本文的三张图都是按当前代码重新画的（PlantUML 源码在同目录，改完重新渲染即可），
> 和上游课程 README 里那张「前端 / 后端 / 中间件 / 存储」四块外链位图不是一回事：
> 这里按**一个请求从进进程到落库要经过什么**来分层，并且把我**还没实现**的监控组件也画进图里、
> 明确标成灰底 `<<未落地>>`。原因是这张图要能在面试里被追问：写上去的每个框都得能指到具体类，
> 指不到的就必须让人一眼看见它是缺口，不能混在实线里。

## 1. 分层架构图

![运行时分层架构](architecture/architecture.png)

| 层 | 职责（为什么单独一层） | 关键类 / 配置 |
| --- | --- | --- |
| 1 接入层 | SSR 和浏览器**位置不同、地址不同**：Node 进程在服务器侧发请求，浏览器在用户机器上发请求，一个 baseURL 满足不了两种位置 | `mianshiya-next-frontend/src/libs/request.ts`，`API_BASE_URL`（运行时）/ `NEXT_PUBLIC_API_BASE_URL`（构建时内联） |
| 2 防护层 | 请求进业务逻辑**之前**的四道闸，越靠前的闸越便宜：先按 IP 挡掉，再谈鉴权和限流 | `blackfilter/BlackIpFilter`（`HIGHEST_PRECEDENCE`）、`utils/ClientIpResolver`、`blackfilter/IpBloomFilter` + `IpWhitelist`、`satoken/SaTokenConfigure` |
| 3 应用层 | 参数校验 + 埋点 + 编排，不含业务规则 | `controller/*`、`sentinel/SentinelRulesManager`、`aop/LogInterceptor` |
| 4 加速层 | 独立成层是因为它是**读路径的全部瓶颈所在**：一次题库详情不缓存要打 6 条 SQL | `cache/MultiLevelCache`、`cache/BankDetailCache`、`cache/MultiLevelCacheProperties` |
| 5 领域层 | 业务规则与降级策略 | `service/impl/QuestionServiceImpl`、`QuestionAiAnalysisServiceImpl`、`ai/*` |
| 6 存储与派生层 | MySQL 是唯一事实源；ES 是派生数据；Redis 只是加速层，**丢了不影响正确性** | `application.yml` Druid、`esdao/QuestionEsDao`、`config/RabbitMqConfig` |
| 7 一致性链路 | 单列一层是因为「三端一致」是这个项目最容易被追问的地方 | `mq/QuestionChangeEventListener`、`mq/QuestionSyncConsumer`、`job/cycle/IncSyncQuestionToEs`、`job/cycle/QuestionReconciliationJob` |
| 8 观测面 | 横切层，也是我这次**自己补的设计**（详见第 5 节） | 已有：`aop/LogInterceptor`、Druid stat、`controller/CacheController`、Sentinel csp.log |

## 2. 读路径：一次题库详情请求

![读路径时序](architecture/flow-read.png)

## 3. 写路径：三端怎么收敛到一致

![写路径时序](architecture/flow-sync.png)

一致性口径：**事件是快通道（秒级），水位线是兜底（60s，防事件丢），全量对账是校准（30min，防前两层都漏）**。
三层不是冗余——去掉任何一层，剩下两层在特定故障下都补不回来（事件丢了要等水位线；水位线的 `gmtModified` 判断如果因为批量回写漏了行，只有全量对账能发现）。

## 4. 针对高并发的优化

| # | 原来的问题 | 做法 | 实测数字（同机相对对比，非容量结论） | 代价 |
| --- | --- | --- | --- | --- |
| 1 | 题库详情每次 6 条 SQL，DB 先扛不住 | Caffeine L1（2048 / 10s，只装判热 key）+ Redis L2（600s ± 300s 抖动）+ 进程内滑窗判热 | 71.5 → **2,857 QPS**，avg 267 → **6.0ms**，SQL 25,740 → **120**，命中率 99.99%，L1 挡掉 170,690 次、只回源 20 次 | 判热阈值决定收益分布：随机读 5000 个 id 时 L1 基本兜不住（L1 54,450 / L2 49,966 / 回源 5,020），只提 2~3 倍。不是「上了多级缓存就全面提速」 |
| 2 | 同 key 高并发同时回源，缓存失效瞬间打穿 DB | Redisson 锁单飞回源，没抢到锁的线程最多等 40 × 50ms 再读 L2 | 压测里回源 20 次对应 170,690 次命中 | 回源线程要等，最坏 2s；锁 lease 30s 到期会放开 |
| 3 | 反复探测不存在的 id，每次都打到 MySQL | L2 写 `__NULL__` 占位 60s | 73,224 条 SQL → **50 条**（50 个 id 各回源一次） | 对响应时间几乎无影响（主键查询本来就快），省的是数据库无效查询；新建数据 60s 内可能读到空 |
| 4 | 同批 key 同一秒集体失效造成雪崩 | L2 TTL 叠加随机抖动（默认 300s） | 未单独压测，属于防御性设计 | 过期时间不可预测，排查「为什么这条还没失效」时要记原始 TTL |
| 5 | 题库详情有「是否带列表 × 分页参数」多种变体，失效时枚举不完要删的 key | key 里带版本号，数据一变 `INCR`，旧 key 整体失去引用等 TTL 回收；同时 `cache:l1:evict` 广播清各实例 L1 | 功能验证过（题目/题库写入确实让缓存作废） | 旧 key 会滞留到自然过期，占内存换简单 |
| 6 | 列表接口可以被一个 IP 无限刷 | Sentinel 热点参数限流：`listQuestionVOByPage` 60/min·IP，`questionAiExplain` 10/min·登录用户（`SphU.entry(资源, IN, 1, userKey)`） | 题目分页 10 线程 60s：两个构建都是 ~9,800 QPS、avg 0.9ms，但 99.99% 请求是被限流挡掉的——**限流本身就是主要防线**，缓存只在配额内起作用 | 被拒的请求 HTTP 仍是 200（业务码），压测判定成功必须看 code 而不是状态码 |
| 7 | 压测机自己就在按 IP 的限流里，测到的数字和系统容量无关 | 可信来源白名单命中就跳过 `SphU.entry`；**只放松限流，不放松封禁** | 80 次快速请求：`WHITELIST_IPS` 为空 `{成功 59, 被限流 21}` → 填 `127.0.0.1` `{成功 80}` → 同 IP 再进黑名单立刻 `403 / 40300` | 白名单不进配置中心、不做布隆前置——它要「一个都不能漏放」，多一次近似判定都是风险 |
| 8 | 名单判定如果每次遍历集合，防护层自己就成了热点 | 布隆前置（「一定不在」直接放行）+ 精确 `HashSet` 复核，`bloom-fpp` 用 3% 换小内存 | 50,000 条整桶重建 **11ms**；5 万次非成员探测实测误判率 **3.07%**（目标 3%）；1000 条 → 7,299 bit / 5 哈希 | 布隆不支持删除，解封只能换新桶；误判的代价是多一次集合查询，不是误封 |
| 9 | AI 讲解要等模型，同步接口会把 Tomcat 线程占满 | SSE 流式输出 + 独立线程池 `aiStreamExecutor`（核心 4 / 最大 16 / 队列 64 / `AbortPolicy`），慢任务不和工作线程抢 | 真实模型（gemini-3.8-flash，3 题样本）单次耗时均值 **51,258ms**，最长一题 120,511ms；Mock provider 均值 81ms。**同步等 51 秒必然打爆线程池**，这是流式不是体验优化而是容量前提 | 队列满直接拒绝（`AbortPolicy`），要前端处理断流；线程池参数是拍的，没有按并发实测调过 |

## 5. 针对高可用的优化

| # | 故障场景 | 现在的兜法 | 状态 |
| --- | --- | --- | --- |
| 1 | 事件发出去了但 ES 写失败 | 手动 ACK + `basicNack` **不重投**，进 DLX 死信队列留证据 | 已落地（`mq/QuestionSyncConsumer`）。不做无限重投：毒消息会把消费者循环占满。但**堆积量目前没人看**，靠人进管理台 |
| 2 | 事务回滚了，事件却已经发出去 | `@TransactionalEventListener(AFTER_COMMIT)`，提交后才发 | 已落地。否则 ES 里留下一条 MySQL 查不到的脏文档 |
| 3 | MQ 整条链路挂了（事件全丢） | 水位线增量任务按 `gmtModified` 补写，并推进 `es_sync_watermark` | 代码就绪，**默认注释掉 `@Component`**（本机无中间件时应用启动失败）。这是当前最大的可用性缺口 |
| 4 | 前两层都漏（批量回写、人工改库） | 三端对账任务比对 MySQL / ES / Redis 计数 | 同上，默认关 |
| 5 | 下游依赖变慢（模型超时、DB 抖动） | Sentinel `DegradeRule`（RT > 3s）熔断；AI 讲解熔断时回落**题库自带题解**（`buildStaticAnswer`，provider 记 `fallback`），题库详情降级返回空 data | 代码就绪。压测里熔断分支**全程未触发**（最快样本 max 555ms），没被压到的分支不算验证过 |
| 6 | 配置中心挂了 / dataId 不存在 | `getConfigAndSignListener` 一步完成首拉 + 挂监听；拉不到就记 error 并**沿用本地兜底名单**。语义上 null / 空白 / 解析失败 / 缺字段一律保留当前名单，只有显式 `blackIpList: []` 才算清空 | 已落地。最容易踩的坑是把「没拿到配置」当成「名单为空」——那等于把刚封的人当场全放出来 |
| 7 | 容器滚动发布时在途请求被掐断 | `server.shutdown=graceful`（+10s）+ `exec java` 让 JVM 成为 PID 1 收到 SIGTERM | 已落地，实测 `docker stop` **1.3s** 内退出（143） |
| 8 | 依赖没起来后端就先起 | compose `depends_on: condition: service_healthy` 卡住启动顺序；服务间走内部网络服务名 | 已落地，实测 mysql/redis/es/rabbit 先 healthy → backend 转 healthy → 前端起来 |
| 9 | 换机器 / 换环境要改配置 | 库地址、端口、Sentinel Dashboard、Druid 白名单全部 `${环境变量:默认值}`；`application-prod.yml` 里删掉硬编码地址 | 已落地。顺带修掉一个真故障：模板残留的 prod 配置写死 `localhost:3306`，容器里的 localhost 是容器自己，这份配置在任何地方都跑不通 |
| 10 | 内存 limit 调整要重新构建镜像 | `-XX:MaxRAMPercentage=75` | 已落地 |
| 11 | L1 失效广播丢失，某个实例留着旧值 | L1 TTL 刻意只给 10s，广播丢了最多脏 10 秒 | 已落地（参数注释里写明了这个意图） |
| 12 | Sentinel 日志目录建不出来导致应用启动即失败 | 镜像里预建 `/app/logs/csp` 并用 `-Dcsp.sentinel.log.dir` 指过去；规则文件挂命名卷 | 已落地（非 root 用户 `--no-create-home` 才会踩到） |

## 6. 观测面：我已经有的和我打算加的

这次重画架构图时，我把「观测」从原来那张图里没有、上游也没画的位置，提成第 8 层单独摆出来——因为上面这些优化里**有一半的失效方式是静默的**（事件丢了、名单被配置变更清空、熔断打开过、DLX 堆积），没有观测面就只能靠用户报障发现。

已落地（可指到类）：

| 能力 | 位置 | 能回答什么问题 |
| --- | --- | --- |
| 请求耗时日志 | `aop/LogInterceptor`（`@Around` 全 Controller） | 哪个接口慢、参数是什么 |
| 慢 SQL 统计 | Druid `stat` / `slow-sql-millis=2000`，dev 开 `stat-view-servlet`、prod 关 | 哪条 SQL 慢、被调用多少次 |
| 缓存命中计数 | `controller/CacheController` 的 `/api/cache/stats` | 压测取前后差值算命中率——第 4 节那组数字就是这么来的 |
| 限流 / 降级留痕 | Sentinel `csp.log` + Dashboard（可选），规则快照落卷 | 这一分钟被拒了多少、熔断开过没有 |
| 进程健康 | 后端 Dockerfile `HEALTHCHECK` 探未登录接口；4 个依赖有 compose healthcheck | 容器是否 ready |

未落地（图里灰底，按优先级）：

1. **结构化访问日志 + MDC traceId**。现在 `LogInterceptor` 每个请求生成一个 UUID，但只打进日志文本，没进 MDC，所以一次请求穿过 Filter → Sentinel → 缓存 → MQ → ES 之后**串不起来**。做法：Filter 里放 MDC + logback-spring.xml 用 JSON encoder，SSE 和 MQ 消费侧手动透传。
2. **Actuator + Micrometer → Prometheus**。pom 里现在**没有 actuator 依赖**，所以：健康检查只能靠 curl 一个业务接口（这个接口依赖 DB，DB 慢会让容器被判定不健康，属于误伤）；缓存命中率、限流拒绝数、降级次数都只是接口里读得到的计数器，没有历史曲线。
3. **Grafana 面板 + 告警**：命中率跌破阈值、DLX 堆积、降级率、Sentinel block 数。第 5 节里三处「靠人看」都收敛到这一项。
4. **兜底同步 / 对账任务常态化开启**：这不是新增组件，是把已有代码的开关打开并配告警——但要先解决「本机没有中间件时应用启动失败」，所以它排在指标化后面。
5. **多实例下的 L1 观测**：`cache:l1:evict` 广播在单实例下永远「自发自收」，看起来正常；真到多实例才有意义，目前没有指标能证明它工作过。

## 7. 这套设计里我认为站不住的地方（面试会问的）

- **单实例**。所有「多实例」相关的设计（L1 广播、判热各自为政、Nacos 下发）都没有在两台机器上验证过。
- **压测是同机相对对比**。客户端、后端、MySQL（共享开发库）、ES/RabbitMQ（Docker）都在一台机器上，绝对值没有参考意义，只有两个构建之间的差可比。
- **熔断和降级分支没有被压到**。规则在，触发路径没有被真实流量验证过。
- **AI 讲解的打分器修过三个 bug，剩下的分数只能当相对参考**。规则式打分器（`perf/ai/ai_quality_eval.py`）最初把「格式合规 + token 便宜」算成 2/3 权重，得出 Mock 75.0 > 真实模型 68.9 > 题库题解 59.7 的排序，明显不对。三个 bug 依次是：只认 `-` 不认 `1.`（真实模型默认吐编号列表，要点被判 0）、`max_tokens` 被思考 token 吃掉导致截断不报警、要点条数把「面试追问方向」一节的列表也计进去（5 条上限只加在要点上）。每修一个只改打分器、不改输入重算，Mock 和题解两条基线分数一分没动，说明修的是打分口径不是内容。修完的真实模型（`gemini-3.1-flash-lite`，20 题）是 85.1 分 > Mock 75.0 > 题解 59.7，排序合理了。但**术语覆盖这一维仍然奖励抄题解**：题解原文命中率 89.1%、和题解 4-gram 重合率 91.2%，术语分 20.9 反而比重新讲解的真实模型 15.1 高——它的总分低全靠「不重复原文」3.5 分和「要点数」0 分把抄袭判下去了。总分不能当质量结论，下一步要么给术语覆盖加「重合率高就打折」的闸门，要么换 LLM-as-judge。
- **真实 provider 刚落地，还没有被流量验证过**。`AiProvider` 现在有两个实现：`MockAiProvider`（本地模板，默认）和 `GeminiAiProvider`（走 OpenAI 兼容端点，密钥只从 `GEMINI_API_KEY` 环境变量读，缺省模型是 `gemini-3.1-flash-lite`，30 秒超时 + 2 次尝试，重试仍失败就抛业务异常让 Controller 的 Tracer 记熔断、回落到题库自带题解）。但它只在评测脚本那种单次调用下验证过，没上过并发：lite 模型 20 题实测单次耗时均值 34.8 秒、中位 24.9 秒、最坏 96.7 秒，输入均值 254 token、输出均值 457 token；换 3.8-flash 时均值 51 秒还直接被 429 限流打回。这条延迟配上 SSE 的线程池（core 4 / max 16 / queue 64 / AbortPolicy），一次讲解要占住一个线程半分钟，能同时服务几个人只有推算没有实测。
