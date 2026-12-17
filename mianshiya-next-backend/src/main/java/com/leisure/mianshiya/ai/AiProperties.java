package com.leisure.mianshiya.ai;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * AI 讲解相关配置。
 */
@Data
@Component
@ConfigurationProperties(prefix = "mianshiya.ai")
public class AiProperties {

    /**
     * 生成方：mock 走本地模板、不调任何外部服务；真实 provider（按量付费）后接。
     * <p>
     * 和 IP 黑名单启停同一个思路：用配置切，不靠注释 @Component，这样同一个产物能区分环境。
     */
    private String provider = "mock";

    /**
     * 提示词版本。改提示词就是换了一份结果，所以版本号既进缓存 key 也进数据库唯一键，
     * 版本一换旧结果整体失去引用，不需要精确删除。
     */
    private String promptVersion = "v1";

    /**
     * 讲解的 L2 过期秒数。同一版提示词下结果是静态的，TTL 只兜「题目被改但没触发失效」的意外。
     */
    private long explainCacheTtlSeconds = 6 * 60 * 60L;

    /**
     * provider=gemini 时生效；key 只从环境变量注入，默认值永远为空
     */
    private Gemini gemini = new Gemini();

    /**
     * Agent 运行时参数（Harness）
     */
    private Agent agent = new Agent();

    /**
     * RAG 检索参数
     */
    private Rag rag = new Rag();

    /**
     * 用户日配额
     */
    private Quota quota = new Quota();

    /**
     * 向量化配置
     */
    private Embedding embedding = new Embedding();

    /**
     * 精排配置（RRF 融合后对候选做交叉编码重排）
     */
    private Rerank rerank = new Rerank();

    @Data
    public static class Agent {

        /**
         * 会话存储：mysql（默认，落库）/ memory（仅本地调试）
         */
        private String store = "mysql";

        /**
         * 单轮用户消息内最多模型调用步数
         */
        private int maxSteps = 6;

        /**
         * 单轮内最多工具调用次数
         */
        private int maxToolCalls = 4;

        /**
         * 上下文 token 预算
         */
        private int maxContextTokens = 6000;

        /**
         * 长会话压缩：未被摘要覆盖的用户轮数超过该值时，把窗口外的历史压成摘要（0 关闭）
         */
        private int summarizeAfterTurns = 12;

        /**
         * 压缩时保留最近多少轮原文（与 max-history-turns 对齐，窗口外才进摘要）
         */
        private int summaryKeepTurns = 6;

        /**
         * 摘要正文字数上限（控成本，也控 system 提示体积）
         */
        private int summaryMaxChars = 600;

        /**
         * 保留最近多少轮对话
         */
        private int maxHistoryTurns = 6;

        /**
         * 最终答复的 5 维质量评分开关。关闭时 AiReply.qualityScore 永远为 null。
         * 纯规则打分零成本、不额外调模型；开启后对每个最终答复同步打分，单测/调试默认开。
         */
        private boolean qualityScoreEnabled = true;
    }

    @Data
    public static class Rag {

        private String indexName = "question_chunk_v1";

        private int dims = 768;

        private int topK = 5;

        private int rrfK = 60;

        private long cacheTtlSeconds = 300;

        /**
         * 启动时是否全量重建 RAG 索引。首次部署或切换 embedding 模型时临时开启一次，
         * 平时保持 false，题目增量由 MQ 同步。
         */
        private boolean fullBuildOnStart = false;
    }

    @Data
    public static class Quota {

        private long dailyTokens = 200_000L;

        private int dailyTurns = 200;
    }

    @Data
    public static class Embedding {

        /**
         * mock=本地确定性哈希（无语义）；bailian=百炼 text-embedding（OpenAI 兼容 /embeddings 协议）
         */
        private String provider = "mock";

        /**
         * key 只从环境变量注入（AI_EMBEDDING_API_KEY），默认值永远为空，不落仓库
         */
        private String apiKey;

        /**
         * OpenAI 兼容 embeddings 端点（整段 URL，POST {model, input, dimensions}）
         */
        private String baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1/embeddings";

        private String model = "text-embedding-v3";

        /**
         * 向量维度，必须与 ES 索引 dense_vector.dims 一致；切换模型/维度后必须全量重建索引
         */
        private int dims = 1024;

        private int timeoutSeconds = 15;

        /**
         * 超长文本截断（embedding 服务有 token 上限，题目切片场景 4000 字符足够）
         */
        private int maxTextLength = 4000;
    }

    @Data
    public static class Rerank {

        /**
         * 总开关：关闭时检索链路保持纯 RRF（回归基线）；开启后 RRF 候选再经精排取 topK
         */
        private boolean enabled = false;

        /**
         * none=不装配；bailian=百炼 gte-rerank-v2（DashScope 原生 text-rerank 协议）
         */
        private String provider = "none";

        /**
         * key 只从环境变量注入（AI_RERANK_API_KEY），不落仓库
         */
        private String apiKey;

        /**
         * DashScope 原生 rerank 端点（整段 URL）
         */
        private String baseUrl = "https://dashscope.aliyuncs.com/api/v1/services/rerank/text-rerank/text-rerank";

        /**
         * gte-rerank-v2（v1 在部分业务空间 key 下返回 AccessDenied）
         */
        private String model = "gte-rerank-v2";

        /**
         * 进入精排的候选数（RRF 先取这么多，再精排到 rag.top-k）
         */
        private int candidateSize = 10;

        /**
         * 单个候选送精排的文本截断（rerank 服务有 token 上限）
         */
        private int maxDocLength = 512;

        private int timeoutSeconds = 5;
    }

    @Data
    public static class Gemini {

        private String apiKey;

        /**
         * OpenAI 兼容端点，与 perf/ai/ai_quality_eval.py 的 real 模式一致
         */
        private String baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions";

        /**
         * 默认取 lite 系：非 lite 的热门模型频繁返 503（容量信号），交互式讲解等不起退避
         */
        private String model = "models/gemini-3.1-flash-lite";

        /**
         * 本机直连 Google 不通时填本地代理（如 127.0.0.1 + 7897）；留空走直连
         */
        private String proxyHost = "";

        private int proxyPort = 0;

        private int timeoutSeconds = 30;

        private int maxAttempts = 2;

        /**
         * 第 n 次重试前等 n * backoff 秒（线性退避）
         */
        private int retryBackoffSeconds = 5;

        private int maxTokens = 1200;
    }
}
