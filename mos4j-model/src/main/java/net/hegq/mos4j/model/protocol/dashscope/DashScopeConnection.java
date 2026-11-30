package net.hegq.mos4j.model.protocol.dashscope;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 百炼（DashScope）原生方言的连接面：鉴权、基址、超时、附加头。
 *
 * <p><b>为什么不复用 OpenAI 的连接面</b>：百炼<b>原生</b>接口（{@code /api/v1/services/…}、
 * {@code /api/v1/tasks/…}）与 OpenAI 兼容模式是两套线格式、两套端点。
 * 共用一个连接类只会在「某天其中一家改了鉴权方式」时牵动另一家——
 * 这正是 T29.1 里 Cohere 没有复用 OpenAI 连接面的同一个理由。
 *
 * <p><b>密钥不外泄</b>：{@link #toString()} 打码。
 *
 * @param apiKey       鉴权密钥（可空 = 无鉴权端点；百炼原生要 {@code Bearer sk-…}）
 * @param baseUrl      基地址（可空 = {@link #DEFAULT_BASE_URL}；末尾斜杠会被吃掉）
 * @param timeout      单次请求超时（可空 = 120s）
 * @param extraHeaders 附加请求头（可空 = 无）
 */
public record DashScopeConnection(String apiKey, String baseUrl, Duration timeout,
                                   Map<String, String> extraHeaders) {

    /** 默认基地址（百炼原生 API）。 */
    public static final String DEFAULT_BASE_URL = "https://dashscope.aliyuncs.com/api/v1";

    /** 默认超时。 */
    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(120);

    /**
     * 常用构造（120s 超时、无附加头）。
     *
     * @param apiKey  密钥（可空）
     * @param baseUrl 基地址（可空）
     * @return 连接面
     */
    public static DashScopeConnection of(String apiKey, String baseUrl) {
        return new DashScopeConnection(apiKey, baseUrl, DEFAULT_TIMEOUT, Map.of());
    }

    /**
     * 补齐默认值（基址去尾斜杠、超时缺省 120s、附加头空表）。
     *
     * @return 归一化后的连接面
     */
    public DashScopeConnection normalized() {
        String base = baseUrl == null || baseUrl.isBlank() ? DEFAULT_BASE_URL : baseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return new DashScopeConnection(apiKey, base,
                timeout == null ? DEFAULT_TIMEOUT : timeout,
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
        return "DashScopeConnection[baseUrl=" + (baseUrl == null || baseUrl.isBlank() ? "（缺省）" : baseUrl)
                + ", apiKey=" + (apiKey == null || apiKey.isBlank() ? "（未设置）" : "***")
                + ", timeout=" + timeout
                + ", extraHeaders=" + (extraHeaders == null ? Map.of() : extraHeaders).keySet() + "]";
    }
}
