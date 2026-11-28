package com.leisure.mianshiya.agent.interview;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.StrUtil;
import com.leisure.mianshiya.common.ErrorCode;
import com.leisure.mianshiya.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;

import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * 简历文件 → 纯文本。
 * <p>
 * 只做「抽取 + 归一化 + 截断」，不落盘、不存原文件：解析结果随面试计划存进
 * {@code ai_session.configJson}，页面刷新/换设备继续面试都还在。
 * <p>
 * 支持格式：PDF（文本层）、Word(docx)、TXT、Markdown。扫描版 PDF 没有文本层，
 * 抽取结果为空时明确提示用户换文件，而不是把空简历塞进提示词。
 */
@Slf4j
public final class ResumeTextExtractor {

    /** 简历正文上限：典型 1~2 页简历 1.5k~3k 字，6k 足够，避免每轮对话重复灌入超大上下文 */
    public static final int MAX_CHARS = 6000;

    private static final String TRUNCATED_MARK = "\n\n（简历内容过长，后续已截断）";

    private static final long MAX_FILE_SIZE = 5 * 1024 * 1024L;

    private ResumeTextExtractor() {
    }

    /** 抽取结果：text 已归一化并截断，truncated 供前端提示 */
    public static final class Result {

        private final String text;

        private final boolean truncated;

        public Result(String text, boolean truncated) {
            this.text = text;
            this.truncated = truncated;
        }

        public String getText() {
            return text;
        }

        public boolean isTruncated() {
            return truncated;
        }
    }

    public static Result extract(String originalFilename, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "简历文件为空");
        }
        if (bytes.length > MAX_FILE_SIZE) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "简历文件不能超过 5MB");
        }
        String suffix = StrUtil.nullToEmpty(FileUtil.extName(originalFilename)).toLowerCase(Locale.ROOT);
        String raw;
        try {
            switch (suffix) {
                case "pdf":
                    raw = extractPdf(bytes);
                    break;
                case "docx":
                    raw = extractDocx(bytes);
                    break;
                case "txt":
                case "md":
                case "markdown":
                    raw = decodeText(bytes);
                    break;
                default:
                    throw new BusinessException(ErrorCode.PARAMS_ERROR,
                            "仅支持 PDF / Word(docx) / TXT / Markdown 格式的简历");
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("简历解析失败，文件：{}", originalFilename, e);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "简历解析失败，请确认文件未加密且内容可复制");
        }
        String normalized = normalize(raw);
        if (StrUtil.isBlank(normalized)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR,
                    "未从简历中识别到文字，可能是扫描版 PDF，请换一份可复制文字的简历");
        }
        int codePoints = normalized.codePointCount(0, normalized.length());
        if (codePoints > MAX_CHARS) {
            int end = normalized.offsetByCodePoints(0, MAX_CHARS);
            return new Result(normalized.substring(0, end) + TRUNCATED_MARK, true);
        }
        return new Result(normalized, false);
    }

    private static String extractPdf(byte[] bytes) throws Exception {
        try (PDDocument document = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document);
        }
    }

    private static String extractDocx(byte[] bytes) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            for (XWPFParagraph paragraph : document.getParagraphs()) {
                sb.append(paragraph.getText()).append('\n');
            }
            // 很多简历用表格排版（左右两栏），只取段落会丢一半内容
            for (XWPFTable table : document.getTables()) {
                for (XWPFTableRow row : table.getRows()) {
                    row.getTableCells().forEach(cell -> sb.append(cell.getText()).append(" | "));
                    sb.append('\n');
                }
            }
        }
        return sb.toString();
    }

    /**
     * 纯文本解码：优先严格 UTF-8（带 BOM 自动剥掉），失败再按 GB18030 ——
     * 国内用户从 Word/记事本导出的 txt 常见 GBK 编码，直接按 UTF-8 读会全是乱码。
     */
    private static String decodeText(byte[] bytes) {
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF
                && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) {
            return new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, Charset.forName("GB18030"));
        }
    }

    /** 换行统一 + 去掉行尾空白 + 压缩连续空行，保住简历里的分点结构 */
    private static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.replace("\r\n", "\n").replace('\r', '\n')
                .replace('\u00A0', ' ');
        StringBuilder sb = new StringBuilder(text.length());
        int blankLines = 0;
        for (String line : text.split("\n", -1)) {
            String trimmed = StrUtil.trimEnd(line);
            if (trimmed.isEmpty()) {
                blankLines++;
                if (blankLines > 2) {
                    continue;
                }
            } else {
                blankLines = 0;
            }
            sb.append(trimmed).append('\n');
        }
        return sb.toString().trim();
    }
}
