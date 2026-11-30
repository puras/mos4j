package net.hegq.mos4j.model.protocol.gemini;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Gemini Interactions 协议的连接配置。
 *
 * <p><b>为什么 Interactions 与 GenerateContent 是两套配置</b>：端点不同（{@code /interactions}
 * vs {@code /models/{model}:generateContent}）、鉴权头相同但线格式不同、模型名的落点也不同
 * （Interactions 的模型名在请求体里，不在路径里）。合成一份配置会让「模型名放哪」这件事
 * 在调用点之间漂移——旧协议的实现不能顺手改。
 *
 * @param apiKey       鉴权密钥（Interactions 用 {@code x-goog-api-key} 头）
 * @param baseUrl      基地址（**含版本段**，如 {@code https://generativelanguage.googleapis.com/v1}）
 * @param model        模型名（进请求体，不是路径）
 * @param timeout      单次请求超时（可空 = 不设超时）
 * @param extraHeaders 附加请求头
 */
public record GeminiInteractionsConfig(
        String apiKey,
        String baseUrl,
        String model,
        Duration timeout,
        Map<String, String> extraHeaders) {

    /**
     * 默认基地址。
     *
     * <p><b>为什么是 {@code /v1}</b>：Interactions 在 {@code v1} 上是 GA（官方 SDK 3.x 默认就指
     * {@code v1}）。只有 beta 面（Managed Agents、Decisions API）才需要 {@code /v1beta}——
     * mos4j 没暴露那些面，所以缺省走 GA。宿主要调 beta 面就显式传 {@code /v1beta} 基址。
     */
    public static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1";

    /** 协议修订头名（官方 SDK 直连 REST 时会自动带上）。 */
    public static final String API_REVISION_HEADER = "Api-Revision";

    /** 协议修订值（Interactions 当前修订号）。 */
    public static final String API_REVISION = "2026-05-20";

    /** 常用配置（无附加头）。 */
    public static GeminiInteractionsConfig of(String apiKey, String baseUrl, String model) {
        return new GeminiInteractionsConfig(apiKey, baseUrl, model, Duration.ofSeconds(120), Map.of());
    }

    /** 补齐默认值。 */
    public GeminiInteractionsConfig normalized() {
        String base = baseUrl == null || baseUrl.isBlank() ? DEFAULT_BASE_URL : baseUrl;
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return new GeminiInteractionsConfig(apiKey, base, model,
                timeout == null ? Duration.ofSeconds(120) : timeout,
                extraHeaders == null ? Map.of() : extraHeaders);
    }

    /**
     * Interactions 端点。
     *
     * <p><b>流式与非流式同端点</b>：靠请求体里的 {@code stream} 区分，不是另开一个路径
     * （这一点与 GenerateContent 的 {@code :streamGenerateContent} 不同）。
     */
    public String interactionsUrl() {
        return normalized().baseUrl() + "/interactions";
    }

    /**
     * 请求头（{@code Api-Revision} + {@code x-goog-api-key} + 附加头）。
     *
     * <p>附加头放在最后：宿主要覆盖协议头（例如换修订号）时能覆盖，不会被默认值压住。
     */
    public Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put(API_REVISION_HEADER, API_REVISION);
        if (apiKey != null && !apiKey.isBlank()) {
            headers.put("x-goog-api-key", apiKey);
        }
        headers.putAll(extraHeaders == null ? Map.of() : extraHeaders);
        return headers;
    }
}
