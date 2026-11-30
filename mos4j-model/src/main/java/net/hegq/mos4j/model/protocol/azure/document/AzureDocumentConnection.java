package net.hegq.mos4j.model.protocol.azure.document;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Azure 文档智能（Document Intelligence）方言的连接面：端点、订阅密钥、API 版本、模型。
 *
 * <p><b>为什么单独一类</b>：这一族的报文（{@code documents:analyze} + 轮询地址在响应头里）
 * 与任何一家的线格式都不一样，硬塞进 OpenAI 连接面只会在「其中一家改了鉴权头」时牵动另一家。
 *
 * <p><b>密钥不外泄</b>：{@link #toString()} 打码。
 *
 * @param subscriptionKey 订阅密钥（可空 = 无鉴权端点）
 * @param endpoint        服务端点（如 {@code https://xxx.cognitiveservices.azure.com}）
 * @param apiVersion      API 版本（可空 = {@link #DEFAULT_API_VERSION}）
 * @param modelId         模型 id（必填；如 {@code prebuilt-layout}）
 */
public record AzureDocumentConnection(String subscriptionKey, String endpoint, String apiVersion,
                                      String modelId) {

    /** 缺省 API 版本（GA）。 */
    public static final String DEFAULT_API_VERSION = "2024-11-30";

    /** 补齐默认值（端点去尾斜杠；API 版本可为空，模型 id 不可）。 */
    public AzureDocumentConnection normalized() {
        String base = endpoint == null || endpoint.isBlank() ? "" : endpoint.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return new AzureDocumentConnection(subscriptionKey, base,
                apiVersion == null || apiVersion.isBlank() ? DEFAULT_API_VERSION : apiVersion,
                modelId == null || modelId.isBlank() ? null : modelId.trim());
    }

    /** 提交解析的地址。 */
    public String analyzeUrl() {
        AzureDocumentConnection effective = normalized();
        if (effective.modelId() == null) {
            throw new IllegalArgumentException("azure-doc: 解析模型 id 不能为空"
                    + "（如 prebuilt-layout；各家资源上可用的解析模型不同，框架不替你猜）");
        }
        return effective.endpoint() + "/documentintelligence/documentModels/"
                + effective.modelId() + ":analyze?api-version=" + effective.apiVersion();
    }

    /** 请求头（鉴权）。 */
    public Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<>();
        if (subscriptionKey != null && !subscriptionKey.isBlank()) {
            headers.put("Ocp-Apim-Subscription-Key", subscriptionKey);
        }
        return headers;
    }

    /** 密钥打码。 */
    @Override
    public String toString() {
        return "AzureDocumentConnection[endpoint=" + (endpoint == null ? "（未设置）" : endpoint)
                + ", subscriptionKey=" + (subscriptionKey == null || subscriptionKey.isBlank()
                ? "（未设置）" : "***")
                + ", apiVersion=" + apiVersion + ", modelId=" + modelId + "]";
    }
}
