package net.hegq.mos4j.model.protocol.openai.speech;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * OpenAI 兼容方言 TTS 端点的线格式（DTO 只描述报文，不放逻辑）。
 *
 * <p><b>响应不是 JSON</b>：{@code POST /audio/speech} 直接回音频字节
 * （{@code Accept: application/octet-stream}），所以这里只有请求体。
 */
final class OpenAiSpeechDtos {

    private OpenAiSpeechDtos() {
    }

    /** 请求体。空字段不写（格式 / 语速是可选旋钮）。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record SpeechRequestDto(
            @JsonProperty("model") String model,
            @JsonProperty("input") String input,
            @JsonProperty("voice") String voice,
            @JsonProperty("response_format") String responseFormat,
            @JsonProperty("speed") Double speed) {
    }
}
