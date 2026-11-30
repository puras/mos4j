package net.hegq.mos4j.model.protocol.openai.chat;

import net.hegq.mos4j.model.protocol.openai.OpenAiConnection;

import java.time.Duration;
import java.util.Map;

/**
 * OpenAI 兼容协议的<b>聊天</b>配置：连接面 + 模型名。
 *
 * <p>连接面（鉴权 / 基址 / 超时 / 附加头）已收口到 {@link OpenAiConnection}——
 * 第二个 kind（embedding）落地后才发现真正共通的是那四样，模型名按 kind 各不相同。
 * 这个类保留下来是为了<b>不破坏既有调用方</b>（源码兼容），内部一律委托给连接面。
 *
 * @param apiKey       鉴权密钥（可空——本地 Ollama 等无鉴权端点）
 * @param baseUrl      基地址（如 {@code https://api.openai.com/v1}）
 * @param model        模型名
 * @param timeout      单次请求超时（可空 = 不设超时）
 * @param extraHeaders 附加请求头（如网关要求的租户头）
 */
public record OpenAiConfig(
        String apiKey,
        String baseUrl,
        String model,
        Duration timeout,
        Map<String, String> extraHeaders) {

    /** 默认基地址。 */
    public static final String DEFAULT_BASE_URL = OpenAiConnection.DEFAULT_BASE_URL;

    /** 常用配置（无附加头）。 */
    public static OpenAiConfig of(String apiKey, String baseUrl, String model) {
        return new OpenAiConfig(apiKey, baseUrl, model, Duration.ofSeconds(120), Map.of());
    }

    /** 连接面（归一化后的鉴权 / 基址 / 超时 / 附加头）。 */
    public OpenAiConnection connection() {
        return new OpenAiConnection(apiKey, baseUrl, timeout, extraHeaders).normalized();
    }

    /** 补齐默认值：基地址为空时用默认，超时为空时用 120s。 */
    public OpenAiConfig normalized() {
        OpenAiConnection connection = connection();
        return new OpenAiConfig(connection.apiKey(), connection.baseUrl(), model,
                connection.timeout(), connection.extraHeaders());
    }

    /** 聊天补全端点。 */
    public String chatCompletionsUrl() {
        return connection().url("/chat/completions");
    }

    /** 请求头（鉴权 + 附加头）。 */
    public Map<String, String> headers() {
        return connection().headers();
    }
}