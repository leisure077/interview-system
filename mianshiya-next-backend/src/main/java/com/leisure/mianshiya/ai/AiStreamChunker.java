package com.leisure.mianshiya.ai;

import cn.hutool.core.util.StrUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 把整段讲解切成适合逐段推送的小块。
 * <p>
 * 首次生成和缓存回放共用这一个切块器：两条路给前端的节奏必须一致，否则前端要为「真的在生成」
 * 和「命中缓存」写两套渲染逻辑。
 * <p>
 * 切块按码点走，不在代理对中间下刀（emoji、生僻字都是一个代理对，劈开就是乱码）。
 * 小块里可能带换行，所以发 SSE 时外层要套一层 JSON —— data 字段里出现裸换行会被 SSE 协议截断，
 * 后半段静默丢掉。
 */
public final class AiStreamChunker {

    /**
     * 单块最大字符数。太小事件数暴涨，太大没有「逐字出来」的效果
     */
    private static final int CHUNK_CHARS = 24;

    private AiStreamChunker() {
    }

    public static List<String> split(String content) {
        List<String> chunks = new ArrayList<>();
        if (StrUtil.isEmpty(content)) {
            return chunks;
        }
        int from = 0;
        while (from < content.length()) {
            int to = from + CHUNK_CHARS >= content.length()
                    ? content.length()
                    : content.offsetByCodePoints(from, CHUNK_CHARS);
            chunks.add(content.substring(from, to));
            from = to;
        }
        return chunks;
    }

    /**
     * 按块回调，拼起来与原文逐字相同
     */
    public static void forEach(String content, Consumer<String> onChunk) {
        for (String chunk : split(content)) {
            onChunk.accept(chunk);
        }
    }
}
