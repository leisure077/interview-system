package com.leisure.mianshiya.ai;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 切块器的两条硬约束：拼回去必须逐字相同，块里不能出现半个字符。
 * <p>
 * 第二条只有带 emoji 和换行的中文正文才会暴露 —— 一个 emoji 在 Java 里是两个 char（代理对），
 * 按下标硬切会把它劈成半个，前端拼出来就是乱码方块。
 */
class AiStreamChunkerTest {

    @Test
    void shouldRebuildContentExactly() {
        String content = "## 一句话结论\n（本地 mock 生成的占位讲解）题目：Redis 如何做分布式锁 😀\n\n## 要点";
        List<String> chunks = AiStreamChunker.split(content);

        assertEquals(content, String.join("", chunks));
        assertTrue(chunks.size() > 1, "整段只出一块等于没有流式");
    }

    @Test
    void shouldNotSplitSurrogatePairs() {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < 40; i++) {
            builder.append("锁😀");
        }
        for (String chunk : AiStreamChunker.split(builder.toString())) {
            char last = chunk.charAt(chunk.length() - 1);
            assertFalse(Character.isHighSurrogate(last), "块尾是半个 emoji：" + chunk);
        }
        assertEquals(builder.toString(), String.join("", AiStreamChunker.split(builder.toString())));
    }

    @Test
    void shouldKeepChunksBounded() {
        List<String> chunks = new ArrayList<>();
        StringBuilder longLine = new StringBuilder();
        for (int i = 0; i < 500; i++) {
            longLine.append('中');
        }
        chunks.addAll(AiStreamChunker.split(longLine.toString()));

        for (String chunk : chunks) {
            assertTrue(chunk.codePointCount(0, chunk.length()) <= 24, "单块超出上限：" + chunk.length());
        }
        assertEquals(500, String.join("", chunks).length());
    }

    @Test
    void shouldReturnEmptyForBlankContent() {
        assertTrue(AiStreamChunker.split(null).isEmpty());
        assertTrue(AiStreamChunker.split("").isEmpty());
    }
}
