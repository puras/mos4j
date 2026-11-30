package net.hegq.mos4j.model.file;

import net.hegq.mos4j.model.Usage;

import java.util.List;

/**
 * 解析结果：块序列 + 用量。
 *
 * @param blocks 内容块（不可变；保持服务端给出的顺序——顺序就是阅读顺序）
 * @param usage  用量（可空 = 服务端不提供 token 口径）
 */
public record ParsedDocument(List<Block> blocks, Usage usage) {

    /**
     * @param blocks 内容块（可空 = 空列表）
     * @param usage  用量（可空）
     */
    public ParsedDocument {
        blocks = blocks == null ? List.of() : List.copyOf(blocks);
    }

    /** 全部块的文本拼起来（宿主只想要纯文本时用；不保留结构）。 */
    public String text() {
        StringBuilder joined = new StringBuilder();
        for (Block block : blocks) {
            if (joined.length() > 0) {
                joined.append('\n');
            }
            joined.append(block.text());
        }
        return joined.toString();
    }
}
