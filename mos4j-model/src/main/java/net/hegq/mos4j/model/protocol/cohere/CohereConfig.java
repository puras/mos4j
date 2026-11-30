package net.hegq.mos4j.model.protocol.cohere;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Cohere 风格方言的连接配置。
 *
 * <p><b>为什么不自个儿去复用 {@code OpenAiConnection}</b>：两家现在的鉴权头恰好都是
 * {@code Authorization: Bearer}，但那是<b>巧合</b>，不是同一个协议事实——共用会让
 * 「某一家改了鉴权方式」牵动另一家的用例。方言之间只共享<b>机制</b>
 * （{@code HttpTransport} 的传输 / 状态码穿透），不共享「这家怎么说话」的配置形状。
 *
 * <p><b>默认基址指向 Cohere v2</b>（{@code https://api.cohere.com/v2}）。Jina / vLLM /
 * 百炼等兼容端点由宿主显式给 {@code baseUrl}——不预设「你也一定是这个地址」。
 *
 * @param apiKey       鉴权密钥（可空 = 无鉴权，本地 vLLM 常见）
 * @param baseUrl      基地址（可空 = {@link #DEFAULT_BASE_URL}；末尾斜杠会被吃掉）
 * @param model        模型名（可空 = 不写 {@code model} 字段，交给服务端缺省）
 * @param timeout      单次请求超时（可空 = 120s）
 * @param extraHeaders 附加请求头（可空 = 无）
 */
public record CohereConfig(String apiKey, String baseUrl, String model, Duration timeout,
                           Map<String, String> extraHeaders) {

    /** 默认基地址（Cohere v2）。 */
    public static final String DEFAULT_BASE_URL = "https://api.cohere.com/v2";

    /**
     * 常用构造（120s 超时、无附加头）。
     *
     * @param apiKey  密钥（可空）
     * @param baseUrl 基地址（可空）
     * @param model   模型名（可空）
     * @return 配置
     */
    public static CohereConfig of(String apiKey, String baseUrl, String model) {
        return new CohereConfig(apiKey, baseUrl, model, Duration.ofSeconds(120), Map.of());
    }

    /** 补齐默认值（基址去尾斜杠、超时缺省 120s、附加头空表）。 */
    public CohereConfig normalized() {
        String base = baseUrl == null || baseUrl.isBlank() ? DEFAULT_BASE_URL : baseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return new CohereConfig(apiKey, base, model,
                timeout == null ? Duration.ofSeconds(120) : timeout,
                extraHeaders == null ? Map.of() : extraHeaders);
    }

    /**
     * 某条端点路径的完整地址。
     *
     * @param path 端点路径（以 {@code /} 开头）
     * @return 完整地址
     */
    public String url(String path) {
        String suffix = path.startsWith("/") ? path : "/" + path;
        return normalized().baseUrl() + suffix;
    }

    /** 请求头（鉴权 + 附加头）。 */
    public Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<>();
        if (apiKey != null && !apiKey.isBlank()) {
            headers.put("Authorization", "Bearer " + apiKey);
        }
        headers.putAll(extraHeaders == null ? Map.of() : extraHeaders);
        return headers;
    }

    /** 密钥打码。 */
    @Override
    public String toString() {
        return "CohereConfig[baseUrl=" + (baseUrl == null || baseUrl.isBlank() ? "（缺省）" : baseUrl)
                + ", model=" + model
                + ", apiKey=" + (apiKey == null || apiKey.isBlank() ? "（未设置）" : "***") + "]";
    }
}