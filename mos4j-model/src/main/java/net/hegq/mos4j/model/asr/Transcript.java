package net.hegq.mos4j.model.asr;

import net.hegq.mos4j.model.Usage;

import java.util.List;
import java.util.Objects;

/**
 * 转写结果。
 *
 * <p><b>用量可能是 {@code null}</b>：ASR 服务端多数只报时长（秒），不报 token。
 * 硬造一个「按字符估的 token 数」是假账——宁可没有，也不要让宿主以为那是真用量。
 *
 * @param text     转写文本（整段）
 * @param usage    用量（可空 = 服务端不提供 token 口径）
 * @param segments 分段（不可变；可空 = 空列表；没有时间戳的服务端就空着）
 */
public record Transcript(String text, Usage usage, List<Segment> segments) {

    /**
     * @param text     文本（可空 = 非法）
     * @param usage    用量（可空）
     * @param segments 分段（可空 = 空列表）
     */
    public Transcript {
        text = Objects.requireNonNull(text, "llm: 转写结果没有文本");
        segments = segments == null ? List.of() : List.copyOf(segments);
    }
}
