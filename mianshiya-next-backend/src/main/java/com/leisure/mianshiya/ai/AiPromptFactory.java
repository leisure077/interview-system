package com.leisure.mianshiya.ai;

import cn.hutool.core.util.StrUtil;
import com.leisure.mianshiya.model.entity.Question;
import org.springframework.stereotype.Component;

/**
 * 提示词组装。
 * <p>
 * 提示词文本和版本号放在同一处：版本号既进缓存 key 也进数据库唯一键，
 * 改了这里的文本就必须同时改 {@code mianshiya.ai.prompt-version}，否则旧结果会继续被当成新结果命中。
 */
@Component
public class AiPromptFactory {

    /**
     * 单个字段送进提示词的上限，超出截断。题解偶尔有几千字的，不截断会把输入 token 顶上去。
     */
    private static final int MAX_FIELD_CHARS = 2000;

    private static final String SYSTEM_PROMPT = String.join("\n",
            "你是资深程序员面试讲师，为一道题补充「参考题解之外的讲解」。",
            "要求：",
            "1. 只依据题目、参考题解和已有解析作答，不要编造题面里没有的事实、数字或接口名。",
            "2. 用 Markdown 输出，结构固定为三节：一句话结论、要点展开、面试追问方向。",
            "3. 要点展开控制在 5 条以内，每条一到两句，写清楚适用场景和容易踩的坑。",
            "4. 如果参考题解已经足够完整，就补充它在真实项目里的用法，不要重复原文。");

    private final AiProperties aiProperties;

    public AiPromptFactory(AiProperties aiProperties) {
        this.aiProperties = aiProperties;
    }

    /**
     * 当前提示词版本，参与缓存 key 与数据库唯一键
     */
    public String promptVersion() {
        return aiProperties.getPromptVersion();
    }

    public AiPrompt build(Question question) {
        String user = String.join("\n",
                "题目：" + nullToEmpty(question.getTitle()),
                "标签：" + nullToEmpty(question.getTags()),
                "参考题解：" + clip(question.getAnswer()),
                "已有解析：" + clip(question.getAnswerAnalysis()));
        return new AiPrompt(SYSTEM_PROMPT, user);
    }

    private String clip(String value) {
        if (StrUtil.isBlank(value)) {
            return "（无）";
        }
        return value.length() > MAX_FIELD_CHARS
                ? value.substring(0, MAX_FIELD_CHARS) + "…（已截断）"
                : value;
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
