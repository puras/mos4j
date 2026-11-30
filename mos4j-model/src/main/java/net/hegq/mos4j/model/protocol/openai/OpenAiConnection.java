package net.hegq.mos4j.model.protocol.openai;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * OpenAI 兼容方言的<b>连接面</b>：鉴权、基址、超时、附加头（与 kind 无关）。
 *
 * <p><b>为什么现在抽出来</b>：T27.5 挂账说「方言级共享层等第二个 kind 落地时再抽——
 * 届时有两个实例才能定形共享面」。embedding 是第一个非 chat kind，两个实例到齐后，
 * 真正共通的只有这四样：<b>怎么鉴权、打到哪个基址、超时多久、带哪些附加头</b>。
 * 模型名<b>不</b>在这里（同一条连接上 chat 叫 {@code gpt-4o-mini}、embedding 叫
 * {@code text-embedding-3-small}）——把它塞进来的话，每种 kind 都得复制一份连接配置
 * 只为改一个字符串。
 *
 * <p><b>不许各 kind 各写一遍</b>：鉴权头拼错的后果是「换族就 401」，基址归一化漏了的
 * 后果是「换族就 404 / 双斜杠」。这类错误只该有一处可以犯。
 *
 * <p><b>密钥不外泄</b>：{@link #toString()} 打码——配置对象不该有「一 print 就进日志」的形状。
 *
 * @param apiKey       鉴权密钥（可空——本地 Ollama / vLLM 等无鉴权端点）
 * @param baseUrl      基地址（可空 = {@link #DEFAULT_BASE_URL}；末尾斜杠会被吃掉）
 * @param timeout      单次请求超时（可空 = 120s）
 * @param extraHeaders 附加请求头（可空 = 无；如网关要求的租户头）
 */
public record OpenAiConnection(String apiKey, String baseUrl, Duration timeout,
                               Map<String, String> extraHeaders) {

    /** 默认基地址。 */
    public static final String DEFAULT_BASE_URL = "https://api.openai.com/v1";

    /** 默认超时。 */
    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(120);

    /**
     * 常用构造（120s 超时、无附加头）。
     *
     * @param apiKey  密钥（可空）
     * @param baseUrl 基地址（可空）
     * @return 连接面
     */
    public static OpenAiConnection of(String apiKey, String baseUrl) {
        return new OpenAiConnection(apiKey, baseUrl, DEFAULT_TIMEOUT, Map.of());
    }

    /**
     * 补齐默认值（基址去尾斜杠、超时缺省 120s、附加头空表）。
     *
     * @return 归一化后的连接面
     */
    public OpenAiConnection normalized() {
        String base = baseUrl == null || baseUrl.isBlank() ? DEFAULT_BASE_URL : baseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return new OpenAiConnection(apiKey, base,
                timeout == null ? DEFAULT_TIMEOUT : timeout,
                extraHeaders == null ? Map.of() : extraHeaders);
    }

    /**
     * 某条端点路径的完整地址（{@code /embeddings} → {@code <base>/embeddings}）。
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
        return "OpenAiConnection[baseUrl=" + (baseUrl == null || baseUrl.isBlank() ? "（缺省）" : baseUrl)
                + ", apiKey=" + (apiKey == null || apiKey.isBlank() ? "（未设置）" : "***")
                + ", timeout=" + timeout
                + ", extraHeaders=" + (extraHeaders == null ? Map.of() : extraHeaders).keySet() + "]";
    }
}