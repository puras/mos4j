package net.hegq.mos4j.model.protocol.openai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.ObjectMapper;

/**
 * OpenAI 兼容方言的错误体（各端点共用：{@code {"error": {...}}} 或 {@code {"message": ...}}）。
 *
 * <p><b>为什么单独一个类型</b>：chat / embedding / rerank / TTS / ASR 五个端点的错误体
 * 是同一个形状，各写一份 DTO 就会漂移（少一个字段 = 错误信息丢一半）。
 *
 * <p><b>两种形状都收</b>：OpenAI 兼容网关的报错有两种流派——包一层 {@code error}
 * （官方形状）与平铺 {@code message}（不少网关与旧端点用这个）。
 */
public final class OpenAiErrorBody {

    private OpenAiErrorBody() {
    }

    /** 错误体（{@code error} 嵌套形状）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ErrorDto(
            @JsonProperty("message") String message,
            @JsonProperty("code") String code,
            @JsonProperty("type") String type) {
    }

    /** 平铺形状（{@code message} 在顶层）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FlatDto(
            @JsonProperty("message") String message,
            @JsonProperty("code") String code,
            @JsonProperty("type") String type) {
    }

    /** 嵌套形状（{@code {"error": {...}}}）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WrapperDto(@JsonProperty("error") ErrorDto error) {
    }

    /**
     * 从响应体里取出错误文本（两种形状都试；取不到就给摘要）。
     *
     * @param mapper Jackson mapper
     * @param body   响应体（可空 / 空白）
     * @return 错误文本
     */
    public static String messageOf(ObjectMapper mapper, String body) {
        if (body == null || body.isBlank()) {
            return "HTTP 错误（响应体为空）";
        }
        try {
            WrapperDto wrapper = mapper.readValue(body, WrapperDto.class);
            if (wrapper != null && wrapper.error() != null
                    && wrapper.error().message() != null && !wrapper.error().message().isBlank()) {
                return wrapper.error().message();
            }
        } catch (RuntimeException ignored) {
            // 不是嵌套形状：试平铺形状
        }
        try {
            ErrorDto flat = mapper.readValue(body, ErrorDto.class);
            if (flat != null && flat.message() != null && !flat.message().isBlank()) {
                return flat.message();
            }
        } catch (RuntimeException ignored) {
            // 都不是：退回摘要
        }
        String trimmed = body.strip();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) + "…" : trimmed;
    }
}
