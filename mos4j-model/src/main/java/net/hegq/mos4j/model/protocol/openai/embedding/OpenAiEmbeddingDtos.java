package net.hegq.mos4j.model.protocol.openai.embedding;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * OpenAI 兼容方言 embedding 端点的线格式（DTO 只描述报文，不放逻辑）。
 *
 * <p><b>为什么不用 chat 的 DTO</b>：两个端点的报文只共用 {@code usage} 的形状，
 * 其余字段毫无关系。共用一套 DTO 会让「embedding 加了 dimensions」变成「chat 的请求体
 * 也多了个字段」——线格式冻结的守护就失效了。
 */
final class OpenAiEmbeddingDtos {

    private OpenAiEmbeddingDtos() {
    }

    /** 请求体。空字段不写（{@code dimensions} / {@code encoding_format} 是可选旋钮）。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record EmbeddingRequestDto(
            @JsonProperty("model") String model,
            @JsonProperty("input") List<String> input,
            @JsonProperty("dimensions") Integer dimensions,
            @JsonProperty("encoding_format") String encodingFormat) {
    }

    /** 响应体。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record EmbeddingResponseDto(
            @JsonProperty("data") List<EmbeddingDataDto> data,
            @JsonProperty("model") String model,
            @JsonProperty("usage") UsageDto usage,
            @JsonProperty("error") ErrorDto error) {
    }

    /**
     * 一条向量。
     *
     * <p>{@code embedding} 的静态类型是 {@code Object}：{@code encoding_format=float} 时是
     * 数字数组，{@code base64} 时是一个字符串。让 Jackson 先按 JSON 形状收下，再由
     * 适配器按请求的格式解码——否则要写两个 DTO 再猜服务端回了哪个。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record EmbeddingDataDto(
            @JsonProperty("index") Integer index,
            @JsonProperty("embedding") Object embedding) {
    }

    /** 用量（embedding 只有输入侧：{@code completion_tokens} 恒为 0，不造第二种用量类型）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record UsageDto(
            @JsonProperty("prompt_tokens") Integer promptTokens,
            @JsonProperty("total_tokens") Integer totalTokens) {
    }

    /** 服务端错误体。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ErrorDto(
            @JsonProperty("message") String message,
            @JsonProperty("code") String code,
            @JsonProperty("type") String type) {
    }
}