package net.hegq.mos4j.model.protocol.openai.realtime;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.realtime.RealtimeEvent;
import net.hegq.mos4j.model.realtime.RealtimeOptions;
import net.hegq.mos4j.model.realtime.RealtimeSession;
import net.hegq.mos4j.model.support.FakeRealtimeServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * OpenAI Realtime 适配器的守护（对本地假 WebSocket 服务，不出网）。
 *
 * <p><b>守的是四件事</b>：握手后第一件事是 {@code session.update}、
 * 文本 / 音频进出的线格式、服务端事件翻译、以及「不认识的事件不丢」。
 */
class OpenAiRealtimeModelTest {

    private FakeRealtimeServer server;

    @BeforeEach
    void setUp() throws IOException {
        server = new FakeRealtimeServer();
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    /** 造一个指向假服务的模型。 */
    private OpenAiRealtimeModel model() {
        return new OpenAiRealtimeModel("sk-test", server.url("/v1/realtime"), "gpt-realtime");
    }

    @Test
    @DisplayName("开场：先发 session.update（配置进去了）")
    void openingSendsSessionUpdate() throws Exception {
        try (RealtimeSession session = model().open(
                new RealtimeOptions("gpt-realtime", "marin", "你是客服", null, null),
                CancellationToken.none())) {
            String first = server.nextText(Duration.ofSeconds(5));
            assertNotNull(first, "开场必须发一条事件");
            assertTrue(first.contains("\"type\":\"session.update\""), first);
            assertTrue(first.contains("\"instructions\":\"你是客服\""), first);
            assertTrue(first.contains("\"voice\":\"marin\""), first);
            assertTrue(first.contains("\"rate\":24000"), first);
        }
    }

    @Test
    @DisplayName("文本输入：走 conversation.item.create")
    void textInputUsesTheDialectEvent() throws Exception {
        try (RealtimeSession session = model().open(RealtimeOptions.defaults(),
                CancellationToken.none())) {
            session.send(new RealtimeEvent.TextInput("你好"));
            server.nextText(Duration.ofSeconds(5));
            String sent = server.nextText(Duration.ofSeconds(5));
            assertNotNull(sent);
            assertTrue(sent.contains("\"type\":\"conversation.item.create\""), sent);
            assertTrue(sent.contains("\"text\":\"你好\""), sent);
        }
    }

    @Test
    @DisplayName("音频输入：base64 走 input_audio_buffer.append")
    void audioInputIsBase64Encoded() throws Exception {
        try (RealtimeSession session = model().open(RealtimeOptions.defaults(),
                CancellationToken.none())) {
            byte[] pcm = new byte[]{1, 2, 3, 4};
            session.send(new RealtimeEvent.AudioInput(pcm));
            server.nextText(Duration.ofSeconds(5));
            String sent = server.nextText(Duration.ofSeconds(5));
            assertNotNull(sent);
            assertTrue(sent.contains("\"type\":\"input_audio_buffer.append\""), sent);
            assertTrue(sent.contains(Base64.getEncoder().encodeToString(pcm)), sent);
        }
    }

    @Test
    @DisplayName("服务端音频增量：翻译成 AudioOutput")
    void serverAudioBecomesAudioOutput() throws Exception {
        try (RealtimeSession session = model().open(RealtimeOptions.defaults(),
                CancellationToken.none())) {
            byte[] pcm = new byte[]{9, 8, 7};
            server.sendText("{\"type\":\"response.audio.delta\",\"delta\":\""
                    + Base64.getEncoder().encodeToString(pcm) + "\"}");
            RealtimeEvent event = session.receive(Duration.ofSeconds(5));
            assertInstanceOf(RealtimeEvent.AudioOutput.class, event);
            assertArrayEquals(pcm, ((RealtimeEvent.AudioOutput) event).pcm());
        }
    }

    @Test
    @DisplayName("服务端转写：增量与完成两种")
    void transcriptsBecomeTextOutput() throws Exception {
        try (RealtimeSession session = model().open(RealtimeOptions.defaults(),
                CancellationToken.none())) {
            server.sendText("{\"type\":\"response.audio_transcript.delta\",\"delta\":\"你好\"}");
            RealtimeEvent delta = session.receive(Duration.ofSeconds(5));
            assertInstanceOf(RealtimeEvent.TextOutput.class, delta);
            assertEquals("你好", ((RealtimeEvent.TextOutput) delta).text());
            assertFalse(((RealtimeEvent.TextOutput) delta).complete());

            server.sendText("{\"type\":\"response.audio_transcript.done\",\"transcript\":\"你好呀\"}");
            RealtimeEvent done = session.receive(Duration.ofSeconds(5));
            assertEquals("你好呀", ((RealtimeEvent.TextOutput) done).text());
            assertTrue(((RealtimeEvent.TextOutput) done).complete());
        }
    }

    @Test
    @DisplayName("服务端错误：翻译成 Failure")
    void serverErrorBecomesFailure() throws Exception {
        try (RealtimeSession session = model().open(RealtimeOptions.defaults(),
                CancellationToken.none())) {
            server.sendText("{\"type\":\"error\",\"error\":{\"code\":\"invalid_request\","
                    + "\"message\":\"模型名不对\"}}");
            RealtimeEvent event = session.receive(Duration.ofSeconds(5));
            assertInstanceOf(RealtimeEvent.Failure.class, event);
            assertEquals("invalid_request", ((RealtimeEvent.Failure) event).code());
            assertTrue(((RealtimeEvent.Failure) event).message().contains("模型名不对"));
        }
    }

    @Test
    @DisplayName("不认识的服务端事件：原样交给宿主（不丢，也不猜）")
    void unknownServerEventIsPassedThrough() throws Exception {
        try (RealtimeSession session = model().open(RealtimeOptions.defaults(),
                CancellationToken.none())) {
            server.sendText("{\"type\":\"rate_limits.updated\",\"x\":1}");
            RealtimeEvent event = session.receive(Duration.ofSeconds(5));
            assertInstanceOf(RealtimeEvent.Raw.class, event);
            assertTrue(((RealtimeEvent.Raw) event).json().contains("rate_limits.updated"));
        }
    }

    @Test
    @DisplayName("逃生舱：原始事件原样发出")
    void rawEventIsSentAsIs() throws Exception {
        try (RealtimeSession session = model().open(RealtimeOptions.defaults(),
                CancellationToken.none())) {
            session.send(new RealtimeEvent.Raw("{\"type\":\"response.create\"}"));
            server.nextText(Duration.ofSeconds(5));
            String sent = server.nextText(Duration.ofSeconds(5));
            assertEquals("{\"type\":\"response.create\"}", sent);
        }
    }

    @Test
    @DisplayName("收不到东西时：超时返回 null（不是死等）")
    void receiveTimesOut() throws Exception {
        try (RealtimeSession session = model().open(RealtimeOptions.defaults(),
                CancellationToken.none())) {
            assertNull(session.receive(Duration.ofMillis(200)));
        }
    }

    @Test
    @DisplayName("取消：令牌触发后连接真的断了")
    void cancellationClosesTheConnection() throws Exception {
        CancellationToken token = CancellationToken.create();
        try (RealtimeSession session = model().open(RealtimeOptions.defaults(), token)) {
            token.cancel();
            // 取消后不能再往会话里写（连接已断）。
            assertFalse(session.isOpen());
        }
    }

    @Test
    @DisplayName("模型名走查询参数（这一版实时接口如此）")
    void modelNameGoesToTheQueryString() throws Exception {
        try (RealtimeSession session = model().open(RealtimeOptions.defaults(),
                CancellationToken.none())) {
            assertNotNull(session);
            assertEquals("/v1/realtime?model=gpt-realtime", server.requestUri());
        }
    }
}
