package net.hegq.mos4j.model.protocol.openai.realtime;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.realtime.AudioFormat;
import net.hegq.mos4j.model.realtime.RealtimeEvent;
import net.hegq.mos4j.model.realtime.RealtimeFrame;
import net.hegq.mos4j.model.realtime.RealtimeOptions;
import net.hegq.mos4j.model.realtime.RealtimeSession;
import net.hegq.mos4j.model.realtime.RealtimeConnection;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * OpenAI Realtime 方言的会话（把方言事件翻译成方言无关事件）。
 *
 * <p><b>线格式</b>（OpenAI Realtime 公开文档）：
 * <pre>
 * 客户端 → 服务端：session.update / conversation.item.create /
 *                input_audio_buffer.append（音频 base64）/ response.create / response.cancel
 * 服务端 → 客户端：response.audio.delta（音频 base64）/
 *                response.audio_transcript.delta|done / response.text.delta|done / error
 * </pre>
 *
 * <p><b>翻译表</b>：音频增量 → {@link RealtimeEvent.AudioOutput}；
 * 转写 / 文本 → {@link RealtimeEvent.TextOutput}；错误 → {@link RealtimeEvent.Failure}。
 * <b>不认识的 服务端事件被忽略</b>（它们多半是信息性的，比如 {@code rate_limits.updated}）。
 *
 * <p><b>逃生舱</b>：{@link RealtimeEvent.Raw} 原样发出（不解析），
 * 宿主要用方言私有的新事件时不必绕开框架。
 */
final class OpenAiRealtimeSession implements RealtimeSession {

    private final RealtimeConnection connection;
    private final RealtimeOptions options;
    private final ObjectMapper mapper = new ObjectMapper();
    private volatile boolean closed;

    OpenAiRealtimeSession(RealtimeConnection connection, RealtimeOptions options) {
        this.connection = connection;
        this.options = options;
    }

    /** 建好连接后的开场：把会话配置发过去（{@code session.update}）。 */
    void start() throws IOException {
        sendJson(sessionUpdate());
    }

    @Override
    public void send(RealtimeEvent event) throws IOException {
        if (event == null) {
            throw new IllegalArgumentException("llm: 实时事件不能为空");
        }
        if (event instanceof RealtimeEvent.TextInput text) {
            sendJson(conversationItem(text.text()));
        } else if (event instanceof RealtimeEvent.AudioInput audio) {
            sendJson(audioAppend(audio.pcm()));
        } else if (event instanceof RealtimeEvent.Raw raw) {
            connection.sendText(raw.json());
        } else {
            throw new IllegalArgumentException("llm: 实时会话不能发这个方向的事件: "
                    + event.getClass().getSimpleName());
        }
    }

    @Override
    public RealtimeEvent receive(Duration timeout) throws IOException {
        RealtimeFrame frame = connection.receive(timeout);
        if (frame == null) {
            return null;
        }
        if (frame instanceof RealtimeFrame.Binary binary) {
            // 二进制帧不是 OpenAI Realtime 的形状（它用 JSON + base64）。
            // 当成模型音频增量收下，总比丢帧好。
            return new RealtimeEvent.AudioOutput(binary.payload());
        }
        return parse(((RealtimeFrame.Text) frame).payload());
    }

    @Override
    public boolean isOpen() {
        return !closed && connection.isOpen();
    }

    @Override
    public void close() {
        closed = true;
        connection.close();
    }

    /** 解析一条服务端事件。 */
    private RealtimeEvent parse(String payload) {
        JsonNode root;
        try {
            root = mapper.readTree(payload);
        } catch (RuntimeException e) {
            // 解析不了的事件不猜：当成失败事件报出去（宿主至少知道服务端说了怪话）。
            return new RealtimeEvent.Failure(null, "无法解析的实时事件: " + payload);
        }
        if (root == null || !root.isObject()) {
            return new RealtimeEvent.Failure(null, "不是对象形式的实时事件: " + payload);
        }
        String type = text(root, "type");
        if (type == null) {
            return new RealtimeEvent.Failure(null, "实时事件没有 type 字段: " + payload);
        }
        return switch (type) {
            case "response.audio.delta" -> {
                byte[] bytes;
                try {
                    bytes = decodeBase64(text(root, "delta"));
                } catch (IllegalArgumentException e) {
                    yield new RealtimeEvent.Failure(null, "实时音频不是合法的 base64");
                }
                yield new RealtimeEvent.AudioOutput(bytes);
            }
            case "response.audio_transcript.delta" -> new RealtimeEvent.TextOutput(text(root, "delta"), false);
            case "response.audio_transcript.done" ->
                    new RealtimeEvent.TextOutput(text(root, "transcript"), true);
            case "response.text.delta" -> new RealtimeEvent.TextOutput(text(root, "delta"), false);
            case "response.text.done" -> new RealtimeEvent.TextOutput(text(root, "text"), true);
            case "error" -> {
                JsonNode error = root.path("error");
                yield new RealtimeEvent.Failure(text(error, "code"), text(error, "message"));
            }
            // 不认识的服务端事件：原样交给宿主（不丢，也不猜）。
            default -> new RealtimeEvent.Raw(payload);
        };
    }

    /** {@code session.update} 的报文（GA 形状：{@code session.audio.input.format}）。 */
    private Map<String, Object> sessionUpdate() {
        Map<String, Object> session = new LinkedHashMap<>();
        session.put("type", "realtime");
        if (options.instructions() != null) {
            session.put("instructions", options.instructions());
        }
        Map<String, Object> audio = new LinkedHashMap<>();
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("format", audioFormat(options.inputFormat()));
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("format", audioFormat(options.outputFormat()));
        if (options.voice() != null) {
            output.put("voice", options.voice());
        }
        audio.put("input", input);
        audio.put("output", output);
        session.put("audio", audio);
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", "session.update");
        event.put("session", session);
        return event;
    }

    /** 音频格式（{@code {"type":"audio/pcm","rate":24000}}）。 */
    private Map<String, Object> audioFormat(AudioFormat format) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("type", "audio/pcm");
        node.put("rate", format == null ? 24000 : format.sampleRate());
        return node;
    }

    /** {@code conversation.item.create}（文本输入）。 */
    private Map<String, Object> conversationItem(String text) {
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("type", "input_text");
        content.put("text", text);
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("type", "message");
        item.put("role", "user");
        item.put("content", java.util.List.of(content));
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", "conversation.item.create");
        event.put("item", item);
        return event;
    }

    /** {@code input_audio_buffer.append}（音频增量走 base64）。 */
    private Map<String, Object> audioAppend(byte[] pcm) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", "input_audio_buffer.append");
        event.put("audio", Base64.getEncoder().encodeToString(pcm));
        return event;
    }

    /** 发一条 JSON 事件。 */
    private void sendJson(Map<String, Object> event) throws IOException {
        connection.sendText(mapper.writeValueAsString(event));
    }

    /** 取字符串字段（可空）。 */
    private static String text(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? null : value.asText();
    }

    /** base64 解码（解不了就当空——半个字节没有总比抛异常好？不行：这里要报错）。 */
    private static byte[] decodeBase64(String value) {
        if (value == null || value.isBlank()) {
            return new byte[0];
        }
        try {
            return Base64.getDecoder().decode(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("llm: 实时音频不是合法的 base64", e);
        }
    }
}
