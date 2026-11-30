package net.hegq.mos4j.model.protocol.openai.realtime;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.realtime.JdkWebSocketTransport;
import net.hegq.mos4j.model.realtime.RealtimeConnection;
import net.hegq.mos4j.model.realtime.RealtimeModel;
import net.hegq.mos4j.model.realtime.RealtimeOptions;
import net.hegq.mos4j.model.realtime.RealtimeSession;
import net.hegq.mos4j.model.realtime.RealtimeTransport;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * OpenAI Realtime 方言的适配器（WebSocket 双向会话）。
 *
 * <p><b>地址</b>：{@code wss://api.openai.com/v1/realtime?model=<模型名>}——
 * 模型名走查询参数（这一版实时接口如此；聊天接口才走请求体）。
 *
 * <p><b>鉴权</b>：{@code Authorization: Bearer <key>}（与其它 OpenAI 端点同源）。
 *
 * <p><b>不做什么</b>：不读环境变量、不要求密钥、不自动重连——
 * 重连是宿主的策略（而且实时会话的「重连」通常意味着「会话已经丢了」，
 * 该由宿主决定是重连还是新建）。
 */
public final class OpenAiRealtimeModel implements RealtimeModel {

    /** 提供方 id（Describe / 日志报它，与注册表名字同源）。 */
    public static final String PROVIDER = "openai";

    /** 缺省地址。 */
    public static final String DEFAULT_BASE_URL = "wss://api.openai.com/v1/realtime";

    /** 缺省握手超时。 */
    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(30);

    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final Duration timeout;
    private final RealtimeTransport transport;

    /**
     * @param apiKey  鉴权密钥（可空 = 无鉴权端点）
     * @param baseUrl 地址（可空 = {@link #DEFAULT_BASE_URL}）
     * @param model   模型名（必填）
     */
    public OpenAiRealtimeModel(String apiKey, String baseUrl, String model) {
        this(apiKey, baseUrl, model, DEFAULT_TIMEOUT, new JdkWebSocketTransport());
    }

    /**
     * @param apiKey   鉴权密钥（可空）
     * @param baseUrl  地址（可空 = 缺省）
     * @param model    模型名（必填）
     * @param timeout  握手超时（可空 = 缺省）
     * @param transport 传输层（宿主可注入自己的 WebSocket 客户端）
     */
    public OpenAiRealtimeModel(String apiKey, String baseUrl, String model, Duration timeout,
                                RealtimeTransport transport) {
        this.apiKey = apiKey == null || apiKey.isBlank() ? null : apiKey;
        this.baseUrl = baseUrl == null || baseUrl.isBlank() ? DEFAULT_BASE_URL : baseUrl.trim();
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException("openai: 实时模型要给出模型名"
                    + "（各家账号上可用模型不同，框架不替你猜）");
        }
        this.model = model.trim();
        this.timeout = timeout == null ? DEFAULT_TIMEOUT : timeout;
        this.transport = transport == null ? new JdkWebSocketTransport() : transport;
    }

    /** 模型名（装配与 Describe 用）。 */
    public String model() {
        return model;
    }

    @Override
    public String provider() {
        return PROVIDER;
    }

    @Override
    public RealtimeSession open(RealtimeOptions options, CancellationToken token) throws IOException {
        RealtimeOptions effective = options == null ? RealtimeOptions.defaults() : options;
        String modelName = effective.model() == null ? model : effective.model();
        URI endpoint = URI.create(baseUrl + "?model=" + encode(modelName));
        Map<String, String> headers = apiKey == null
                ? Map.of()
                : Map.of("Authorization", "Bearer " + apiKey);
        RealtimeConnection connection = transport.connect(endpoint, headers, timeout, token);
        OpenAiRealtimeSession session = new OpenAiRealtimeSession(connection, effective);
        session.start();
        return session;
    }

    /** 查询参数转义（模型名里有斜杠 / 冒号时不能裸拼）。 */
    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
