package net.hegq.mos4j.model.assembly;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 提供方连接配置：跨协议共通的三个值（密钥 / 基址 / 模型名）。
 *
 * <p><b>为什么只有这三个</b>：协议差异都收口在各自的 {@code Config} 里（超时、附加头、
 * 协议版本）；跨协议真正共通的就是「连哪、拿什么钥匙、聊哪个模型」。三个值都允许为空：
 * 密钥可以空（本地 Ollama 这类无鉴权端点），基址可以空（用协议缺省），
 * 模型名可以空（用协议缺省模型名）。
 *
 * <p><b>模型域不替你决定密钥必需与否</b>：校验是宿主的策略
 * （{@code Mos4j.defaultModel} 那一层做，缺密钥就报错并说清看哪个变量）。
 *
 * <p><b>密钥不外泄</b>：{@link #toString()} 给密钥打码——示例代码里出现
 * 「一 print 就把密钥打进日志」的形状，是事故的起点。
 *
 * @param apiKey 鉴权密钥（可空 = 无鉴权）
 * @param baseUrl 基地址（可空 = 协议缺省地址）
 * @param model   模型名（可空 = 协议缺省模型名）
 */
public record ProviderConfig(String apiKey, String baseUrl, String model) {

    /** 注册表 / 配置表的键名：密钥。 */
    public static final String KEY_API_KEY = "api_key";

    /** 注册表 / 配置表的键名：基地址。 */
    public static final String KEY_BASE_URL = "base_url";

    /** 注册表 / 配置表的键名：模型名。 */
    public static final String KEY_MODEL = "model";

    /** 常用构造。 */
    public static ProviderConfig of(String apiKey, String baseUrl, String model) {
        return new ProviderConfig(apiKey, baseUrl, model);
    }

    /**
     * 从配置表读（键名见 {@link #KEY_API_KEY} 等；缺键 = {@code null}）。
     *
     * @param config 配置表（可空 = 空表）
     * @return 连接配置
     */
    public static ProviderConfig from(Map<String, String> config) {
        Map<String, String> source = config == null ? Map.of() : config;
        return new ProviderConfig(source.get(KEY_API_KEY), source.get(KEY_BASE_URL),
                source.get(KEY_MODEL));
    }

    /**
     * 回写成配置表（空值不写）。
     *
     * <p>空值不写是有意的：塞空串进去等于对协议层谎称「有鉴权、值是空」。
     *
     * @return 配置表（只含非空值）
     */
    public Map<String, String> toMap() {
        Map<String, String> config = new LinkedHashMap<>();
        putIfPresent(config, KEY_API_KEY, apiKey);
        putIfPresent(config, KEY_BASE_URL, baseUrl);
        putIfPresent(config, KEY_MODEL, model);
        return Map.copyOf(config);
    }

    /** 密钥打码：配置对象不该有「一 print 就把密钥打进日志」的形状。 */
    @Override
    public String toString() {
        return "ProviderConfig[model=" + model
                + ", baseUrl=" + (isBlank(baseUrl) ? "（协议缺省）" : baseUrl)
                + ", apiKey=" + (isBlank(apiKey) ? "（未设置）" : "***") + "]";
    }

    private static void putIfPresent(Map<String, String> config, String key, String value) {
        if (!isBlank(value)) {
            config.put(key, value);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
