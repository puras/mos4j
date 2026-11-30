package net.hegq.mos4j.model.transport;

import java.util.Arrays;
import java.util.Objects;

/**
 * multipart/form-data 的一个部件（文件上传的最小单元）。
 *
 * <p><b>为什么要有它</b>：音频上传、文档上传都要把「文件 + 元信息（文件名 / 类型）」
 * 一起发出去，而 JSON 信封装不下字节。multipart 是各家事实上的做法
 * （OpenAI 兼容的 {@code /audio/transcriptions} 就是它）。
 *
 * <p><b>字节不进日志</b>：{@link #toString()} 只报字段名、类型与长度。
 *
 * @param name        字段名（如 {@code file} / {@code model}）
 * @param content     内容字节（构造时防御性复制）
 * @param fileName    文件名（可空 = 不是文件，是普通字段）
 * @param contentType 内容类型（可空 = 不写该头）
 */
public record MultipartPart(String name, byte[] content, String fileName, String contentType) {

    /**
     * @param name        字段名（可空 / 空白 = 非法）
     * @param content     内容字节（可空 = 非法）
     * @param fileName    文件名（可空 / 空白 = 按无文件名处理）
     * @param contentType 内容类型（可空 / 空白 = 按无类型处理）
     */
    public MultipartPart {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("llm: multipart 部件没有字段名");
        }
        if (content == null) {
            throw new IllegalArgumentException("llm: multipart 部件没有内容");
        }
        content = content.clone();
        fileName = blankToNull(fileName);
        contentType = blankToNull(contentType);
    }

    /** 文本字段（如 {@code model=whisper-1}）。 */
    public static MultipartPart text(String name, String value) {
        if (value == null) {
            throw new IllegalArgumentException("llm: multipart 文本字段没有内容: " + name);
        }
        return new MultipartPart(name, value.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                null, "text/plain; charset=UTF-8");
    }

    /** 文件字段（带文件名与内容类型）。 */
    public static MultipartPart file(String name, byte[] content, String fileName, String contentType) {
        return new MultipartPart(name, content, fileName, contentType);
    }

    /** 内容字节（副本）。 */
    @Override
    public byte[] content() {
        return content.clone();
    }

    /** 是否文件字段（按有无文件名判断）。 */
    public boolean file() {
        return fileName != null;
    }

    /** 字节不进日志。 */
    @Override
    public String toString() {
        return "MultipartPart[name=" + name + ", fileName=" + fileName
                + ", contentType=" + contentType + ", size=" + content.length + "]";
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        return other instanceof MultipartPart that
                && name.equals(that.name)
                && Arrays.equals(content, that.content)
                && Objects.equals(fileName, that.fileName)
                && Objects.equals(contentType, that.contentType);
    }

    @Override
    public int hashCode() {
        return 31 * (31 * (31 * name.hashCode() + Arrays.hashCode(content))
                + Objects.hashCode(fileName)) + Objects.hashCode(contentType);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
