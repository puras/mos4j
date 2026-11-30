package net.hegq.mos4j.model.file;

import java.util.Objects;

/**
 * 解析结果里的一个块。
 *
 * <p><b>{@code type} 用方言自己的词</b>（{@code heading} / {@code paragraph} / {@code table}…）：
 * 各家对块的分类法不一样，硬统一成一套枚举等于猜。宿主要跨方言比较时再自己映射。
 *
 * @param type 块类型（方言给的词，如 {@code paragraph}）
 * @param text 块文本
 * @param page 页码（可空 = 服务端不提供页码）
 */
public record Block(String type, String text, Integer page) {

    /**
     * @param type 块类型（可空 / 空白 = 非法）
     * @param text 块文本（可空 = 非法）
     * @param page 页码（可空；非正数 = 非法）
     */
    public Block {
        if (type == null || type.isBlank()) {
            throw new IllegalArgumentException("llm: 内容块没有类型");
        }
        text = Objects.requireNonNull(text, "llm: 内容块没有文本");
        if (page != null && page < 1) {
            throw new IllegalArgumentException("llm: 页码从 1 开始");
        }
    }
}
