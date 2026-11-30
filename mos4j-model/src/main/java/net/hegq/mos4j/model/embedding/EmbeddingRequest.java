package net.hegq.mos4j.model.embedding;

import java.util.List;
import java.util.Locale;

/**
 * 一次嵌入请求：一批文本 + 两个可选旋钮。
 *
 * @param inputs         待嵌入的文本（至少一段；不可变副本，顺序即结果顺序）
 * @param dimensions     目标维度（可空 = 用模型原生维度；<b>透传，不本地截断</b>）
 * @param encodingFormat 线格式（可空 = 方言缺省；{@code float} / {@code base64}）
 */
public record EmbeddingRequest(List<String> inputs, Integer dimensions, String encodingFormat) {

    /** 线格式：浮点数组（OpenAI 缺省）。 */
    public static final String FORMAT_FLOAT = "float";

    /** 线格式：base64 编码的 {@code float32} 小端数组（体积小一半，需本地解码）。 */
    public static final String FORMAT_BASE64 = "base64";

    /**
     * @param inputs         待嵌入文本（可空 / 空表 / 含空白项 = 非法——空输入不做请求，
     *                       也不返回空向量：那等于把「没算」伪装成「算出来是空的」）
     * @param dimensions     目标维度（可空；给了就必须是正数）
     * @param encodingFormat 线格式（空白按「方言缺省」处理）
     */
    public EmbeddingRequest {
        if (inputs == null || inputs.isEmpty()) {
            throw new IllegalArgumentException("llm: 嵌入请求没有输入文本");
        }
        for (int i = 0; i < inputs.size(); i++) {
            String input = inputs.get(i);
            if (input == null || input.isBlank()) {
                throw new IllegalArgumentException("llm: 嵌入请求的第 " + i + " 段文本为空白");
            }
        }
        inputs = List.copyOf(inputs);
        if (dimensions != null && dimensions <= 0) {
            throw new IllegalArgumentException("llm: 嵌入维度必须是正数（给的是 " + dimensions + "）");
        }
        encodingFormat = blankToNull(encodingFormat);
        if (encodingFormat != null) {
            encodingFormat = encodingFormat.toLowerCase(Locale.ROOT);
            if (!FORMAT_FLOAT.equals(encodingFormat) && !FORMAT_BASE64.equals(encodingFormat)) {
                // 本地能解的只有这两种：收了别的值就等于假装支持，最后在解析处炸。
                throw new IllegalArgumentException("llm: 不支持的编码格式 \"" + encodingFormat
                        + "\"（支持: " + FORMAT_FLOAT + " / " + FORMAT_BASE64 + "）");
            }
        }
    }

    /**
     * 一段文本的请求（无维度 / 无编码格式）。
     *
     * @param text 文本
     * @return 请求
     */
    public static EmbeddingRequest of(String text) {
        return new EmbeddingRequest(List.of(text), null, null);
    }

    /**
     * 一批文本的请求（无维度 / 无编码格式）。
     *
     * @param inputs 文本
     * @return 请求
     */
    public static EmbeddingRequest of(List<String> inputs) {
        return new EmbeddingRequest(inputs, null, null);
    }

    /**
     * 一批文本 + 目标维度。
     *
     * @param inputs     文本
     * @param dimensions 目标维度
     * @return 请求
     */
    public static EmbeddingRequest of(List<String> inputs, Integer dimensions) {
        return new EmbeddingRequest(inputs, dimensions, null);
    }

    /** 文本段数（= 期望的向量个数）。 */
    public int size() {
        return inputs.size();
    }

    /** 是否要求了 base64 线格式（方言据此决定解不解码）。 */
    public boolean base64() {
        return FORMAT_BASE64.equals(encodingFormat);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}