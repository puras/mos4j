package net.hegq.mos4j.model.protocol.cohere.rerank;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.StatusError;
import net.hegq.mos4j.model.Usage;
import net.hegq.mos4j.model.protocol.cohere.CohereConfig;
import net.hegq.mos4j.model.rerank.RerankModel;
import net.hegq.mos4j.model.rerank.RerankRequest;
import net.hegq.mos4j.model.rerank.RerankResponse;
import net.hegq.mos4j.model.rerank.RerankResult;
import net.hegq.mos4j.model.transport.HttpTransport;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Cohere 风格 {@code POST /rerank} 的重排序适配器。
 *
 * <p><b>为什么是「Cohere 风格」而不是「OpenAI 方言」</b>：OpenAI 至今没有官方 rerank 口径，
 * 而 Cohere 的 {@code /rerank} 是事实标准（Jina / vLLM / 百炼 / SiliconFlow 都兼容这一形状）。
 * 把 rerank 塞进 {@code protocol.openai.rerank} 会撒一个谎：那套报文并不来自 OpenAI。
 *
 * <p><b>三条关键语义</b>：
 * <ol>
 *   <li><b>下标对位</b>：结果里的 {@code index} 是候选在<b>请求数组</b>里的原始位置，
 *       原样带出（宿主靠它把分数贴回自己的数组）。服务端不回 index 时按数组顺序补，
 *       <b>不按文档文本反查</b>（同一文本出现两次就会错）。</li>
 *   <li><b>降序</b>：按分数降序排好再返回。服务端本来就降序，但「本来就」不是契约；
 *       有的网关在 {@code top_n} 截断后顺序不稳，稳定排序（同分保留服务端顺序）由这里保证。</li>
 *   <li><b>{@code top_n}</b>：透传给服务端（省它的带宽），并<b>本地再截一次</b>——
 *       网关忽略 {@code top_n} 时，宿主不该收到比要的更多。</li>
 * </ol>
 */
public final class CohereRerankModel implements RerankModel {

    /** 提供方 id（Describe / 日志报它，与注册表名字、矩阵里的方言 id 同源）。 */
    public static final String PROVIDER = "cohere";

    private final CohereConfig config;
    private final HttpTransport transport;
    private final ObjectMapper mapper;

    /**
     * @param config 连接配置（可空 = 全缺省）
     */
    public CohereRerankModel(CohereConfig config) {
        this(config, new HttpTransport(config == null
                ? CohereConfig.of(null, null, null).timeout() : config.normalized().timeout()));
    }

    /**
     * @param config    连接配置（可空 = 全缺省）
     * @param transport 传输层（宿主可注入以复用连接池）
     */
    public CohereRerankModel(CohereConfig config, HttpTransport transport) {
        this.config = config == null ? CohereConfig.of(null, null, null) : config.normalized();
        this.transport = transport;
        this.mapper = new ObjectMapper();
    }

    @Override
    public String provider() {
        return PROVIDER;
    }

    @Override
    public RerankResponse rerank(RerankRequest request, CancellationToken cancellation) {
        if (request == null) {
            throw new IllegalArgumentException("llm: 重排序请求不能为空");
        }
        CancellationToken token = cancellation == null ? CancellationToken.none() : cancellation;
        token.throwIfCancelled();
        try {
            String body = mapper.writeValueAsString(new CohereRerankDtos.RerankRequestDto(
                    blankToNull(config.model()), request.query(), request.documents(),
                    request.topN(), Boolean.TRUE));
            HttpTransport.HttpResponseBody raw = transport.send(
                    config.url("/rerank"), body, config.headers(), false, token);
            CohereRerankDtos.RerankResponseDto parsed;
            try (InputStream in = raw.body()) {
                parsed = mapper.readValue(in, CohereRerankDtos.RerankResponseDto.class);
            }
            token.throwIfCancelled();
            if (parsed.message() != null && !parsed.message().isBlank()
                    && (parsed.results() == null || parsed.results().isEmpty())) {
                throw new StatusError(PROVIDER, 0, parsed.message());
            }
            return toResponse(request, parsed);
        } catch (HttpTransport.TransportStatusException e) {
            throw new StatusError(PROVIDER, e.statusCode(), errorText(e.body()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("cohere: 重排序请求被中断");
        } catch (IOException e) {
            throw new UncheckedIOException("cohere: 重排序请求失败", e);
        }
    }

    // ---------------------------------------------------------------- 线格式 → 统一模型

    private RerankResponse toResponse(RerankRequest request,
                                      CohereRerankDtos.RerankResponseDto dto) {
        List<CohereRerankDtos.RerankResultDto> raw =
                dto.results() == null ? List.of() : dto.results();
        List<RerankResult> results = new ArrayList<>(raw.size());
        for (int position = 0; position < raw.size(); position++) {
            CohereRerankDtos.RerankResultDto item = raw.get(position);
            int index = item.index() == null ? position : item.index();
            if (index < 0 || index >= request.size()) {
                // 越界说明服务端的下标不是「请求里的位置」，贴回去就会错位——直接失败。
                throw new IllegalStateException("llm: cohere 返回的结果下标越界（" + index
                        + "，请求 " + request.size() + " 篇）");
            }
            double score = item.relevanceScore() == null ? 0d : item.relevanceScore();
            results.add(new RerankResult(index, score, documentText(item.document())));
        }
        results.sort(Comparator.comparingDouble(RerankResult::score).reversed());
        // 截断在排序之后：topN 要的是「最相关的 N 条」，不是「服务端先给的 N 条」。
        // （契约层也会排一次，那是兜底；这里的排序是为了能正确截断。）
        if (request.topN() != null && results.size() > request.topN()) {
            results = new ArrayList<>(results.subList(0, request.topN()));
        }
        return new RerankResponse(results, toUsage(dto.meta()));
    }

    /** 文档原文：{@code {"text":…}} 或字符串，其他形状按「没回显」处理。 */
    private static String documentText(Object document) {
        if (document instanceof String text) {
            return text;
        }
        if (document instanceof java.util.Map<?, ?> map) {
            Object text = map.get("text");
            return text instanceof String value ? value : null;
        }
        return null;
    }

    /** 用量：优先 token 口径，退回计费单位；输出侧恒为 0。 */
    private static Usage toUsage(CohereRerankDtos.MetaDto meta) {
        if (meta == null) {
            return null;
        }
        Integer input = meta.tokens() == null ? null : meta.tokens().inputTokens();
        if (input != null) {
            return new Usage(input, 0, 0, input, null);
        }
        Integer units = meta.billedUnits() == null ? null : meta.billedUnits().searchUnits();
        if (units != null) {
            // 计费单位不是 token，但它确实是「这次调用花了多少」的唯一数字：
            // 塞进 promptTokens 并让 total 与它一致，好过报一个看起来像 token 的 0。
            return new Usage(units, 0, 0, units, null);
        }
        return null;
    }

    /** 非 2xx 的错误文本。 */
    private String errorText(String body) {
        if (body == null || body.isBlank()) {
            return "HTTP 错误（响应体为空）";
        }
        try {
            CohereRerankDtos.RerankResponseDto parsed =
                    mapper.readValue(body, CohereRerankDtos.RerankResponseDto.class);
            if (parsed.message() != null && !parsed.message().isBlank()) {
                return parsed.message();
            }
        } catch (RuntimeException ignored) {
            // 不是标准错误体：退回摘要
        }
        String trimmed = body.strip();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) + "…" : trimmed;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}