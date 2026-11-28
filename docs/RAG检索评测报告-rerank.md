# RAG 检索评测报告（回归集 v1 · rerank）

> 可复现：`python .scripts/eval_rag.py [BASE]`，数据集 `.scripts/rag_golden.json`（20 条：对口 8 / 近似 8 / 无关 4）。
> 指标：题目级 Recall@5 与 MRR（同一题多切片取最高名次）；无关 query 不判分，仅人工审阅 top1。

## 总体结果

| 指标 | 数值 |
| --- | --- |
| Recall@5（对口+近似，16 条） | 100.0% |
| MRR（同上） | 0.919 |
| 平均单次检索耗时(ms) | 489 |
| Recall@5（对口） | 100.0% |
| MRR（对口） | 1.000 |
| Recall@5（近似） | 100.0% |
| MRR（近似） | 0.838 |

## 逐条明细

| id | 类型 | query | 期望题 | 题目级排名 | Recall@5 | 耗时(ms) |
| --- | --- | --- | --- | --- | --- | --- |
| exact-01 | 对口 | HashMap的put过程 | 205 | 1 | Y | 1281 |
| exact-02 | 对口 | SQL 注入 | 53 | 1 | Y | 508 |
| exact-03 | 对口 | JavaScript 闭包的应用 | 12 | 1 | Y | 433 |
| exact-04 | 对口 | Kubernetes 核心概念 | 61 | 1 | Y | 363 |
| exact-05 | 对口 | Dockerfile 优化 | 62 | 1 | Y | 440 |
| exact-06 | 对口 | XSS 与 CSRF | 51 | 1 | Y | 362 |
| exact-07 | 对口 | CompletableFuture | 164 | 1 | Y | 424 |
| exact-08 | 对口 | 观察者模式 | 42 | 1 | Y | 589 |
| para-01 | 近似 | HTTPS 握手为什么要用数字证书 | 7 | 1 | Y | 315 |
| para-02 | 近似 | HashMap 查找一个 key 的内部流程是怎样的 | 204 | 1 | Y | 449 |
| para-03 | 近似 | 为什么存金额要用 BigDecimal 而不是 double | 116 | 1 | Y | 533 |
| para-04 | 近似 | 线程安全的 List 有哪些实现，写时复制是怎么回事 | 194 | 1 | Y | 470 |
| para-05 | 近似 | React 更新时是怎么对比新旧虚拟 DOM 节点的 | 28 | 5 | Y | 493 |
| para-06 | 近似 | 重写 equals 为什么必须同时重写 hashCode | 157 | 2 | Y | 485 |
| para-07 | 近似 | 双重检查锁定的单例为什么字段要加 volatile | 169 | 1 | Y | 466 |
| para-08 | 近似 | CAP 理论之下分布式事务该如何取舍 | 59 | 1 | Y | 479 |

### 无关 query 的 top1（人工审阅区）

| id | query | top1 题 | top1 标题 | RRF 分 |
| --- | --- | --- | --- | --- |
| irrel-01 | 红烧肉怎么做才软烂不腻 | 50 | .gitignore 不生效 | 0.006 |
| irrel-02 | 明天上海天气怎么样适合穿什么 | 70 | 过拟合 | 0.053 |
| irrel-03 | 周杰伦有哪些经典专辑 | 158 | java 里 string的常用方法 | 0.006 |
| irrel-04 | 出国旅游办护照签证流程 | 67 | A/B 测试 | 0.048 |
