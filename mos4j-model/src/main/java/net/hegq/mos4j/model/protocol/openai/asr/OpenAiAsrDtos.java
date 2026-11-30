package net.hegq.mos4j.model.protocol.openai.asr;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * OpenAI 兼容方言 ASR 端点的线格式（DTO 只描述报文，不放逻辑）。
 *
 * <p><b>响应有三种格式</b>：{@code json}（只有 {@code text}）、{@code verbose_json}
 * （多出 {@code segments} 与时长）、{@code text} / {@code srt} / {@code vtt}（纯文本）。
 * 适配器固定请求 {@code verbose_json}——只有它带时间戳，而时间戳是转写结果的主要价值。
 */
final class OpenAiAsrDtos {

    private OpenAiAsrDtos() {
    }

    /** 响应体（verbose_json 形状；普通 json 只有 {@code text}）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record TranscriptionResponseDto(
            @JsonProperty("text") String text,
            @JsonProperty("task") String task,
            @JsonProperty("language") String language,
            @JsonProperty("duration") Double duration,
            @JsonProperty("segments") List<SegmentDto> segments) {
    }

    /** 一段时间戳。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record SegmentDto(
            @JsonProperty("id") Integer id,
            @JsonProperty("seek") Integer seek,
            @JsonProperty("start") Double start,
            @JsonProperty("end") Double end,
            @JsonProperty("text") String text) {
    }
}
