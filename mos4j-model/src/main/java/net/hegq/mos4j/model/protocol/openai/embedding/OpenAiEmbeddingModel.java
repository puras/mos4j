package net.hegq.mos4j.model.protocol.openai.embedding;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.StatusError;
import net.hegq.mos4j.model.Usage;
import net.hegq.mos4j.model.chat.EmptyResponseException;
import net.hegq.mos4j.model.embedding.EmbeddingModel;
import net.hegq.mos4j.model.embedding.EmbeddingRequest;
import net.hegq.mos4j.model.embedding.EmbeddingResponse;
import net.hegq.mos4j.model.protocol.openai.OpenAiConnection;
import net.hegq.mos4j.model.transport.HttpTransport;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Base64;
import java.util.List;

/**
 * OpenAI 兼容方言的 embedding 适配器（{@code POST /embeddings}）。
 *
 * <p>DeepSeek / 通义 / 智谱 / Ollama / vLLM / TEI 等兼容网关共用同一形状。
 *
 * <p><b>本类只做协议映射</b>：连接（鉴权 / 基址 / 超时）由 {@link OpenAiConnection} 给，
 * 传输与状态码穿透由 {@link HttpTransport} 给，这里只负责「统一模型 ⇄ 线格式」。
 *
 * <p><b>三条关键语义</b>：
 * <ol>
 *   <li><b>顺序</b>：服务端在 {@code data[].index} 里给出下标，按它归位；
 *       缺下标时按数组顺序（有些网关不回 index）。<b>不按文本做键</b>——同一段文本
 *       出现两次就会错配。</li>
 *   <li><b>维度透传</b>：{@code dimensions} 原样发出（OpenAI 的 Matryoshka 截断在服务端做），
 *       <b>本地不截断</b>——本地截断等于改了模型语义（前 k 维不是「小模型」，是别的东西）。</li>
 *   <li><b>空响应与空向量</b>：{@code data} 为空 → {@link EmptyResponseException}（瞬时故障，
 *       值得重试）；单条向量长度为 0 → 同样是坏响应，也翻成 {@code EmptyResponseException}。
 *       「维度为 0 的向量」不是「算出来是空」，是服务端坏了。</li>
 * </ol>
 */
public final class OpenAiEmbeddingModel implements EmbeddingModel {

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
    public OpenAiEmbeddingModel(OpenAiConnection connection, String model) {
        this(connection, model, new HttpTransport(
                connection == null ? OpenAiConnection.DEFAULT_TIMEOUT : connection.normalized().timeout()));
    }

    /**
     * @param connection 连接面（可空 = 全缺省）
     * @param model      模型名
     * @param transport  传输层（宿主可注入以复用连接池）
     */
    public OpenAiEmbeddingModel(OpenAiConnection connection, String model, HttpTransport transport) {
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException("llm: embedding 模型名不能为空");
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
    public EmbeddingResponse embed(EmbeddingRequest request, CancellationToken cancellation) {
        if (request == null) {
            throw new IllegalArgumentException("llm: embedding 请求不能为空");
        }
        CancellationToken token = cancellation == null ? CancellationToken.none() : cancellation;
        token.throwIfCancelled();
        try {
            String body = mapper.writeValueAsString(new OpenAiEmbeddingDtos.EmbeddingRequestDto(
                    model, request.inputs(), request.dimensions(), request.encodingFormat()));
            HttpTransport.HttpResponseBody raw = transport.send(
                    connection.url("/embeddings"), body, connection.headers(), false, token);
            OpenAiEmbeddingDtos.EmbeddingResponseDto parsed;
            try (InputStream in = raw.body()) {
                parsed = mapper.readValue(in, OpenAiEmbeddingDtos.EmbeddingResponseDto.class);
            }
            token.throwIfCancelled();
            if (parsed.error() != null && parsed.error().message() != null) {
                throw new StatusError(PROVIDER, 0, parsed.error().message());
            }
            return toResponse(request, parsed);
        } catch (HttpTransport.TransportStatusException e) {
            throw new StatusError(PROVIDER, e.statusCode(), errorText(e.body()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("openai: embedding 请求被中断");
        } catch (IOException e) {
            throw new UncheckedIOException("openai: embedding 请求失败", e);
        }
    }

    // ---------------------------------------------------------------- 线格式 → 统一模型

    private EmbeddingResponse toResponse(EmbeddingRequest request,
                                         OpenAiEmbeddingDtos.EmbeddingResponseDto dto) {
        List<OpenAiEmbeddingDtos.EmbeddingDataDto> data = dto.data();
        if (data == null || data.isEmpty()) {
            throw new EmptyResponseException();
        }
        if (data.size() != request.size()) {
            // 条数对不上不是瞬时故障，是服务端把请求理解错了（或网关截断了批次）：
            // 按顺序硬塞会让第 i 段文本拿到别人的向量——静默错配，比直接失败糟得多。
            throw new IllegalStateException("llm: openai 返回了 " + data.size() + " 条向量，"
                    + "请求的是 " + request.size() + " 段文本（顺序无法对位）");
        }
        float[][] vectors = new float[request.size()][];
        for (int position = 0; position < data.size(); position++) {
            OpenAiEmbeddingDtos.EmbeddingDataDto item = data.get(position);
            int index = item.index() == null ? position : item.index();
            if (index < 0 || index >= request.size()) {
                throw new IllegalStateException("llm: openai 返回的向量下标越界（" + index
                        + "，请求 " + request.size() + " 段）");
            }
            if (vectors[index] != null) {
                throw new IllegalStateException("llm: openai 返回了重复的向量下标（" + index + "）");
            }
            vectors[index] = decode(item.embedding(), index);
        }
        for (int i = 0; i < vectors.length; i++) {
            if (vectors[i] == null) {
                throw new IllegalStateException("llm: openai 少返回了下标 " + i + " 的向量");
            }
        }
        String reported = dto.model() == null || dto.model().isBlank() ? model : dto.model();
        return new EmbeddingResponse(List.of(vectors), toUsage(dto.usage()), reported);
    }

    /** 一条向量：数字数组（float）或 base64 字符串（float32 小端）。 */
    private static float[] decode(Object embedding, int index) {
        if (embedding instanceof List<?> values) {
            float[] vector = new float[values.size()];
            for (int i = 0; i < values.size(); i++) {
                Object value = values.get(i);
                if (!(value instanceof Number number)) {
                    throw new IllegalStateException("llm: openai 第 " + index
                            + " 条向量的第 " + i + " 维不是数字");
                }
                vector[i] = number.floatValue();
            }
            return requireNonEmpty(vector, index);
        }
        if (embedding instanceof String base64) {
            byte[] bytes = Base64.getDecoder().decode(base64);
            if (bytes.length % Float.BYTES != 0) {
                throw new IllegalStateException("llm: openai 第 " + index
                        + " 条向量的 base64 长度不是 4 的倍数（" + bytes.length + " 字节）");
            }
            float[] vector = new float[bytes.length / Float.BYTES];
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(vector);
            return requireNonEmpty(vector, index);
        }
        throw new IllegalStateException("llm: openai 第 " + index + " 条向量既不是数组也不是 base64 字符串");
    }

    /** 维度为 0 = 坏响应（瞬时故障的口径：值得重试，但不该被当成「算出空向量」）。 */
    private static float[] requireNonEmpty(float[] vector, int index) {
        if (vector.length == 0) {
            throw new EmptyResponseException("llm: openai 第 " + index + " 条向量维度为 0");
        }
        return vector;
    }

    /** 用量：embedding 只有输入侧，输出恒为 0（不造 {@code EmbeddingUsage}——口径就一套）。 */
    private static Usage toUsage(OpenAiEmbeddingDtos.UsageDto dto) {
        if (dto == null) {
            return null;
        }
        int prompt = dto.promptTokens() == null ? 0 : dto.promptTokens();
        int total = dto.totalTokens() == null ? prompt : dto.totalTokens();
        return new Usage(prompt, 0, 0, total, null);
    }

    /** 非 2xx 的错误文本（能解析出 message 就用它，否则给响应体摘要）。 */
    private String errorText(String body) {
        if (body == null || body.isBlank()) {
            return "HTTP 错误（响应体为空）";
        }
        try {
            OpenAiEmbeddingDtos.ErrorDto error =
                    mapper.readValue(body, OpenAiEmbeddingDtos.ErrorDto.class);
            if (error.message() != null && !error.message().isBlank()) {
                return error.message();
            }
        } catch (RuntimeException ignored) {
            // 不是标准错误体：退回摘要
        }
        String trimmed = body.strip();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) + "…" : trimmed;
    }
}