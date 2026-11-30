package net.hegq.mos4j.model.protocol.openai.speech;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Artifact;
import net.hegq.mos4j.model.StatusError;
import net.hegq.mos4j.model.chat.EmptyResponseException;
import net.hegq.mos4j.model.protocol.openai.AudioTypes;
import net.hegq.mos4j.model.protocol.openai.OpenAiConnection;
import net.hegq.mos4j.model.protocol.openai.OpenAiErrorBody;
import net.hegq.mos4j.model.speech.SpeechModel;
import net.hegq.mos4j.model.speech.SpeechRequest;
import net.hegq.mos4j.model.transport.HttpTransport;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * OpenAI 兼容方言的 TTS 适配器（{@code POST /audio/speech}）。
 *
 * <p><b>响应是二进制，不是 JSON 信封</b>：这一族与 chat / embedding 的最大差别就在这里——
 * 服务端直接回音频字节（{@code Content-Type: audio/mpeg} 等），
 * 所以走 {@link HttpTransport#sendBinary} 的同一条路，而不是「JSON 里塞 base64」。
 *
 * <p><b>产物形态</b>：{@link Artifact.InMemory}（落盘归宿主——沿用 T25.3 口径⑦）。
 *
 * <p><b>格式不透传未知值</b>：{@link AudioTypes#mediaTypeOf(String)} 对不认识的格式
 * 直接拒绝——发一个自己都标不出媒体类型的格式过去，服务端回的 400 会被误当成「模型不可用」。
 */
public final class OpenAiSpeechModel implements SpeechModel {

    /** 提供方 id（Describe / 日志报它，与注册表名字同源）。 */
    public static final String PROVIDER = "openai";

    private final OpenAiConnection connection;
    private final String model;
    private final HttpTransport transport;
    private final ObjectMapper mapper;

    /**
     * @param connection 连接面（鉴权 / 基址 / 超时；可空 = 全缺省、无密钥）
     * @param model      模型名
     */
    public OpenAiSpeechModel(OpenAiConnection connection, String model) {
        this(connection, model, new HttpTransport(
                connection == null ? OpenAiConnection.DEFAULT_TIMEOUT : connection.normalized().timeout()));
    }

    /**
     * @param connection 连接面（可空 = 全缺省）
     * @param model      模型名
     * @param transport  传输层（宿主可注入以复用连接池）
     */
    public OpenAiSpeechModel(OpenAiConnection connection, String model, HttpTransport transport) {
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException("llm: TTS 模型名不能为空");
        }
        this.connection = connection == null ? OpenAiConnection.of(null, null) : connection.normalized();
        this.model = model;
        this.transport = transport;
        this.mapper = new ObjectMapper();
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
    public Artifact synthesize(SpeechRequest request, CancellationToken cancellation) {
        if (request == null) {
            throw new IllegalArgumentException("llm: 合成请求不能为空");
        }
        CancellationToken token = cancellation == null ? CancellationToken.none() : cancellation;
        token.throwIfCancelled();
        String format = request.format() == null ? AudioTypes.DEFAULT_FORMAT : request.format();
        String mediaType = AudioTypes.mediaTypeOf(format);
        try {
            String body = mapper.writeValueAsString(new OpenAiSpeechDtos.SpeechRequestDto(
                    model, request.text(), request.voice(), format, request.speed()));
            Map<String, String> headers = new LinkedHashMap<>(connection.headers());
            headers.put("Accept", "application/octet-stream");
            HttpTransport.HttpResponseBody raw = transport.send(
                    connection.url("/audio/speech"), body, headers, false, token);
            byte[] audio;
            try (InputStream in = raw.body()) {
                audio = in.readAllBytes();
            }
            token.throwIfCancelled();
            if (audio.length == 0) {
                // 空体 = 瞬时故障（网关抖了一下），值得重试；不是「合成了 0 秒音频」。
                throw new EmptyResponseException("llm: openai TTS 返回了空音频体");
            }
            return new Artifact.InMemory(audio, mediaType, "speech." + AudioTypes.extensionOf(mediaType));
        } catch (HttpTransport.TransportStatusException e) {
            throw new StatusError(PROVIDER, e.statusCode(), errorText(e.body()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("openai: TTS 请求被中断");
        } catch (IOException e) {
            throw new UncheckedIOException("openai: TTS 请求失败", e);
        }
    }

    /** 非 2xx 的错误文本（能解析出 message 就用它，否则给响应体摘要）。 */
    private String errorText(String body) {
        return OpenAiErrorBody.messageOf(mapper, body);
    }
}
