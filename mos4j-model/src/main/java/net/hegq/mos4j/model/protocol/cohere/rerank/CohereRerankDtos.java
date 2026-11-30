package net.hegq.mos4j.model.protocol.cohere.rerank;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Cohere 风格 {@code /rerank} 端点的线格式（DTO 只描述报文）。
 *
 * <p>兼容面：Cohere v2 / Jina / vLLM / 百炼 rerank 都吃同一形状
 * （{@code query} + {@code documents} + {@code top_n}，回 {@code results[].index/relevance_score}）。
 */
final class CohereRerankDtos {

    private CohereRerankDtos() {
    }

    /** 请求体（可选字段不写）。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record RerankRequestDto(
            @JsonProperty("model") String model,
            @JsonProperty("query") String query,
            @JsonProperty("documents") List<String> documents,
            @JsonProperty("top_n") Integer topN,
            @JsonProperty("return_documents") Boolean returnDocuments) {
    }

    /** 响应体。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record RerankResponseDto(
            @JsonProperty("results") List<RerankResultDto> results,
            @JsonProperty("meta") MetaDto meta,
            @JsonProperty("message") String message) {
    }

    /**
     * 一条结果。
     *
     * <p>{@code document} 的形状随服务端而定：Cohere v2 回 {@code {"text": …}}，
     * 部分网关直接回字符串，还有的（没开 {@code return_documents}）压根不回。
     * 所以静态类型是 {@code Object}，由适配器按形状取文本。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record RerankResultDto(
            @JsonProperty("index") Integer index,
            @JsonProperty("relevance_score") Double relevanceScore,
            @JsonProperty("document") Object document) {
    }

    /** 元信息（计费单位 / token 用量）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record MetaDto(
            @JsonProperty("billed_units") BilledUnitsDto billedUnits,
            @JsonProperty("tokens") TokensDto tokens) {
    }

    /** 计费单位（Cohere：一次 rerank 记 {@code search_units}）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record BilledUnitsDto(@JsonProperty("search_units") Integer searchUnits) {
    }

    /** token 用量（新版 Cohere / Jina 会给）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record TokensDto(@JsonProperty("input_tokens") Integer inputTokens) {
    }
}