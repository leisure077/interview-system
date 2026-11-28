package com.leisure.mianshiya.agent.rag;

import cn.hutool.core.util.StrUtil;
import com.leisure.mianshiya.model.entity.Question;

import java.util.ArrayList;
import java.util.List;

/**
 * 题目切片器：标题单独一块，题面 / 答案 / 解析按段落与句子切分。
 * <p>
 * 单块 ≤500 字、重叠 80 字，每题最多 12 块：既保证检索粒度，又避免单题把索引撑爆。
 */
public class QuestionChunker {

    public static final int MAX_CHUNK_LENGTH = 500;

    public static final int OVERLAP = 80;

    public static final int MAX_CHUNKS_PER_QUESTION = 12;

    public List<QuestionChunk> chunk(Question question) {
        List<QuestionChunk> chunks = new ArrayList<>();
        if (question == null || question.getId() == null) {
            return chunks;
        }
        String title = StrUtil.nullToEmpty(question.getTitle());
        String tags = StrUtil.nullToEmpty(question.getTags());
        if (StrUtil.isNotBlank(title)) {
            chunks.add(new QuestionChunk(question.getId(), title, tags, "TITLE", title));
        }
        addChunks(chunks, question, "CONTENT", question.getContent());
        addChunks(chunks, question, "ANSWER", question.getAnswer());
        addChunks(chunks, question, "ANALYSIS", question.getAnswerAnalysis());
        if (chunks.size() > MAX_CHUNKS_PER_QUESTION) {
            return new ArrayList<>(chunks.subList(0, MAX_CHUNKS_PER_QUESTION));
        }
        return chunks;
    }

    private void addChunks(List<QuestionChunk> chunks, Question question, String type, String text) {
        if (StrUtil.isBlank(text) || chunks.size() >= MAX_CHUNKS_PER_QUESTION) {
            return;
        }
        for (String piece : split(text)) {
            if (chunks.size() >= MAX_CHUNKS_PER_QUESTION) {
                return;
            }
            chunks.add(new QuestionChunk(question.getId(), question.getTitle(), question.getTags(), type, piece));
        }
    }

    /**
     * 滑窗切分：优先在标点处断开，避免把一句话拦腰截断
     */
    public List<String> split(String text) {
        List<String> pieces = new ArrayList<>();
        if (StrUtil.isBlank(text)) {
            return pieces;
        }
        String normalized = text.replace("\r\n", "\n").trim();
        int start = 0;
        while (start < normalized.length()) {
            int end = Math.min(start + MAX_CHUNK_LENGTH, normalized.length());
            if (end < normalized.length()) {
                int cut = lastPunctuation(normalized, start, end);
                if (cut > start + MAX_CHUNK_LENGTH / 2) {
                    end = cut;
                }
            }
            String piece = normalized.substring(start, end).trim();
            if (StrUtil.isNotBlank(piece)) {
                pieces.add(piece);
            }
            if (end >= normalized.length()) {
                break;
            }
            start = Math.max(end - OVERLAP, start + 1);
        }
        return pieces;
    }

    private int lastPunctuation(String text, int start, int end) {
        for (int i = end - 1; i > start; i--) {
            char c = text.charAt(i);
            if (c == '\n' || c == '。' || c == '！' || c == '？' || c == '；' || c == '.' || c == '!' || c == '?') {
                return i + 1;
            }
        }
        return end;
    }
}
