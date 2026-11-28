package com.leisure.mianshiya.agent.rag;

import com.leisure.mianshiya.model.entity.Question;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 题目切片：标题独立成块、长文本按标点滑窗、单题块数封顶。
 */
class QuestionChunkerTest {

    private final QuestionChunker chunker = new QuestionChunker();

    @Test
    void nullOrMissingIdShouldReturnEmpty() {
        assertTrue(chunker.chunk(null).isEmpty());
        assertTrue(chunker.chunk(new Question()).isEmpty(), "没有 id 的题目不能进索引");
    }

    @Test
    void titleShouldBeItsOwnChunk() {
        Question question = question(1L, "JVM 内存模型", "JVM");
        question.setContent("题面");
        question.setAnswer("答案");

        List<QuestionChunk> chunks = chunker.chunk(question);

        assertEquals(3, chunks.size());
        QuestionChunk title = chunks.get(0);
        assertEquals("TITLE", title.getChunkType());
        assertEquals("JVM 内存模型", title.getChunkText());
        assertEquals("JVM", title.getTags());
        assertEquals("CONTENT", chunks.get(1).getChunkType());
        assertEquals("ANSWER", chunks.get(2).getChunkType());
    }

    @Test
    void blankSectionsShouldNotProduceChunks() {
        Question question = question(2L, "标题", null);
        question.setContent("   ");
        question.setAnswer(null);
        question.setAnswerAnalysis("");

        List<QuestionChunk> chunks = chunker.chunk(question);

        assertEquals(1, chunks.size());
        assertEquals("TITLE", chunks.get(0).getChunkType());
    }

    @Test
    void longTextShouldSplitWithinChunkLimitWithOverlap() {
        String sentence = "这是一句用于测试切分的中文句子。";
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 200; i++) {
            text.append(sentence);
        }
        List<String> pieces = chunker.split(text.toString());

        assertTrue(pieces.size() > 1, "超长文本必须被切成多块");
        for (String piece : pieces) {
            assertTrue(piece.length() <= QuestionChunker.MAX_CHUNK_LENGTH,
                    "单块长度不得超过 " + QuestionChunker.MAX_CHUNK_LENGTH);
        }
        // 相邻块应有重叠：后一块的开头能在前一块的尾部找到
        String prevTail = pieces.get(0).substring(
                Math.max(0, pieces.get(0).length() - QuestionChunker.OVERLAP));
        assertTrue(pieces.get(1).startsWith(prevTail), "相邻切片需要保留重叠，避免语义被拦腰截断");
    }

    @Test
    void chunkCountPerQuestionShouldBeCapped() {
        Question question = question(3L, "标题", "tag");
        String huge = "很长的一段内容。".repeat(2000);
        question.setContent(huge);
        question.setAnswer(huge);
        question.setAnswerAnalysis(huge);

        List<QuestionChunk> chunks = chunker.chunk(question);

        assertTrue(chunks.size() <= QuestionChunker.MAX_CHUNKS_PER_QUESTION);
    }

    private Question question(Long id, String title, String tags) {
        Question question = new Question();
        question.setId(id);
        question.setTitle(title);
        question.setTags(tags);
        return question;
    }
}
