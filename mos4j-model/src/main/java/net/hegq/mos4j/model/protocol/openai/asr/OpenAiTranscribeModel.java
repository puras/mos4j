package net.hegq.mos4j.model.protocol.openai.asr;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Source;
import net.hegq.mos4j.model.StatusError;
import net.hegq.mos4j.model.asr.Segment;
import net.hegq.mos4j.model.asr.Transcript;
import net.hegq.mos4j.model.asr.TranscribeModel;
import net.hegq.mos4j.model.chat.EmptyResponseException;
import net.hegq.mos4j.model.protocol.openai.AudioTypes;
import net.hegq.mos4j.model.protocol.openai.OpenAiConnection;
import net.hegq.mos4j.model.protocol.openai.OpenAiErrorBody;
import net.hegq.mos4j.model.transport.HttpTransport;
import net.hegq.mos4j.model.transport.MultipartPart;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/**
 * OpenAI 兼容方言的 ASR 适配器（{@code POST /audio/transcriptions}）。
 *
 * <p><b>请求是 multipart，不是 JSON</b>：音频以文件部件上传（字段名 {@code file}，
 * 带文件名与媒体类型），模型名与响应格式是普通字段。走
 * {@link HttpTransport#sendMultipart}——鉴权、超时、取消在这一层只实现一次。
 *
 * <p><b>固定请求 {@code verbose_json}</b>：只有它带时间戳分段。
 * 宿主拿到一整段没有时间信息的文本，基本没法做字幕或对齐——那正是 ASR 的价值所在。
 *
 * <p><b>用量可能为空</b>：这个端点只报时长（秒），不报 token。
 * 硬造一个「按字符估的 token」是假账，所以 {@link Transcript#usage()} 是 {@code null}。
 */
public final class OpenAiTranscribeModel implements TranscribeModel {

    /** 提供方 id（Describe / 日志报它，与注册表名字同源）。 */
    public static final String PROVIDER = "openai";

    /** 响应格式（要时间戳就必须用它）。 */
    private static final String RESPONSE_FORMAT = "verbose_json";

    private final OpenAiConnection connection;
    private final String model;
    private final HttpTransport transport;
    private final ObjectMapper mapper;

    /**
     * @param connection 连接面（鉴权 / 基址 / 超时；可空 = 全缺省、无密钥）
     * @param model      模型名
     */
    public OpenAiTranscribeModel(OpenAiConnection connection, String model) {
        this(connection, model, new HttpTransport(
                connection == null ? OpenAiConnection.DEFAULT_TIMEOUT : connection.normalized().timeout()));
    }

    /**
     * @param connection 连接面（可空 = 全缺省）
     * @param model      模型名
     * @param transport  传输层（宿主可注入以复用连接池）
     */
    public OpenAiTranscribeModel(OpenAiConnection connection, String model, HttpTransport transport) {
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException("llm: ASR 模型名不能为空");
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
    public Transcript transcribe(Source source, CancellationToken cancellation) {
        if (source == null) {
            throw new IllegalArgumentException("llm: 转写请求不能为空");
        }
        CancellationToken token = cancellation == null ? CancellationToken.none() : cancellation;
        token.throwIfCancelled();
        byte[] audio = source.readAll();
        if (audio.length == 0) {
            throw new IllegalArgumentException("llm: 转写原料没有内容");
        }
        token.throwIfCancelled();
        try {
            List<MultipartPart> parts = new ArrayList<>();
            parts.add(MultipartPart.file("file", audio, fileName(source), source.mediaType()));
            parts.add(MultipartPart.text("model", model));
            parts.add(MultipartPart.text("response_format", RESPONSE_FORMAT));
            HttpTransport.HttpResponseBody raw = transport.sendMultipart(
                    connection.url("/audio/transcriptions"), parts, connection.headers(), token);
            OpenAiAsrDtos.TranscriptionResponseDto parsed;
            try (InputStream in = raw.body()) {
                parsed = mapper.readValue(in, OpenAiAsrDtos.TranscriptionResponseDto.class);
            }
            token.throwIfCancelled();
            return toTranscript(parsed);
        } catch (HttpTransport.TransportStatusException e) {
            throw new StatusError(PROVIDER, e.statusCode(), OpenAiErrorBody.messageOf(mapper, e.body()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("openai: 转写请求被中断");
        } catch (IOException e) {
            throw new UncheckedIOException("openai: 转写请求失败", e);
        }
    }

    /** 线格式 → 统一模型。 */
    private Transcript toTranscript(OpenAiAsrDtos.TranscriptionResponseDto dto) {
        String text = dto == null ? null : dto.text();
        if (text == null || text.isBlank()) {
            // 空转写 = 坏响应（瞬时故障，值得重试）；不是「这段音频真的没说话」。
            throw new EmptyResponseException("llm: openai 转写返回了空文本");
        }
        List<Segment> segments = new ArrayList<>();
        if (dto.segments() != null) {
            for (OpenAiAsrDtos.SegmentDto segment : dto.segments()) {
                if (segment == null || segment.text() == null) {
                    continue;
                }
                double start = segment.start() == null ? 0 : segment.start();
                double end = segment.end() == null ? start : segment.end();
                segments.add(new Segment(start, end, segment.text()));
            }
        }
        return new Transcript(text, null, segments);
    }

    /** 上传时的文件名（服务端常按扩展名判格式，所以扩展名不能瞎给）。 */
    private static String fileName(Source source) {
        if (source instanceof Source.OnPath path) {
            return path.fileName();
        }
        return "audio." + AudioTypes.extensionOf(source.mediaType());
    }
}
