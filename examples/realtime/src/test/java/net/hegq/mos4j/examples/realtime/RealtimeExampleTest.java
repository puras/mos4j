package net.hegq.mos4j.examples.realtime;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.realtime.AudioFormat;
import net.hegq.mos4j.model.realtime.RealtimeEvent;
import net.hegq.mos4j.model.realtime.RealtimeFrame;
import net.hegq.mos4j.model.realtime.RealtimeModel;
import net.hegq.mos4j.model.realtime.RealtimeOptions;
import net.hegq.mos4j.model.realtime.RealtimeSession;
import net.hegq.mos4j.model.realtime.RealtimeTransport;
import net.hegq.mos4j.model.protocol.openai.realtime.OpenAiRealtimeModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 实时示例的守护（不碰网络：宿主自带传输层，把服务端消息回放一遍）。
 *
 * <p>这个用例本身就是示例的一部分：**传输层可替换**（{@link RealtimeTransport} 是 SPI）——
 * 宿主有自己的长连接池 / 代理 / 鉴权网关时，换实现即可，语义层不动。
 */
class RealtimeExampleTest {

    /** 宿主自带的回环传输：把发出去的话记下来，把准备好的服务端事件回放。 */
    private static final class LoopbackTransport implements RealtimeTransport {
        private final List<String> sent = new ArrayList<>();
        private final Deque<RealtimeFrame> inbox = new ArrayDeque<>();

        @Override
        public net.hegq.mos4j.model.realtime.RealtimeConnection connect(URI endpoint,
                                                                       Map<String, String> headers,
                                                                       Duration timeout,
                                                                       CancellationToken token) {
            return new net.hegq.mos4j.model.realtime.RealtimeConnection() {
                private boolean open = true;

                @Override
                public void sendText(String payload) {
                    sent.add(payload);
                }

                @Override
                public void sendBinary(byte[] payload) {
                    sent.add("binary:" + payload.length);
                }

                @Override
                public RealtimeFrame receive(Duration wait) {
                    return inbox.poll();
                }

                @Override
                public boolean isOpen() {
                    return open;
                }

                @Override
                public void close() {
                    open = false;
                }
            };
        }

        /** 排入一条服务端事件。 */
        void push(String json) {
            inbox.add(new RealtimeFrame.Text(json));
        }
    }

    private static RealtimeModel model(LoopbackTransport transport) {
        return new OpenAiRealtimeModel("sk-test", "wss://example.invalid/v1/realtime",
                "gpt-realtime", Duration.ofSeconds(5), transport);
    }

    @Test
    @DisplayName("连上先发 session.update（会话配置由宿主给）")
    void sessionUpdateIsSentOnOpen() throws IOException {
        LoopbackTransport transport = new LoopbackTransport();

        try (RealtimeSession session = model(transport).open(
                new RealtimeOptions(null, "alloy", "简洁一点",
                        new AudioFormat(24000, 1, 16), new AudioFormat(24000, 1, 16)),
                CancellationToken.none())) {
            assertEquals(1, transport.sent.size());
            String update = transport.sent.get(0);
            assertTrue(update.contains("\"type\":\"session.update\""), update);
            assertTrue(update.contains("简洁一点"), update);
            assertTrue(update.contains("24000"), update);
            assertTrue(session.isOpen());
        }
    }

    @Test
    @DisplayName("文本输入走 conversation.item.create")
    void textInputBecomesConversationItem() throws IOException {
        LoopbackTransport transport = new LoopbackTransport();

        try (RealtimeSession session = model(transport).open(RealtimeOptions.defaults(),
                CancellationToken.none())) {
            session.send(new RealtimeEvent.TextInput("你好"));

            assertTrue(transport.sent.get(1).contains("conversation.item.create"),
                    transport.sent.get(1));
            assertTrue(transport.sent.get(1).contains("你好"), transport.sent.get(1));
        }
    }

    @Test
    @DisplayName("服务端增量翻译成事件；不认识的事件原样透传")
    void serverEventsAreTranslatedOrPassedThrough() throws IOException {
        LoopbackTransport transport = new LoopbackTransport();
        transport.push("{\"type\":\"response.audio_transcript.delta\",\"delta\":\"你好\"}");
        transport.push("{\"type\":\"response.weird.new_thing\",\"payload\":{\"x\":1}}");

        try (RealtimeSession session = model(transport).open(RealtimeOptions.defaults(),
                CancellationToken.none())) {
            RealtimeEvent first = session.receive(Duration.ofSeconds(1));
            assertInstanceOf(RealtimeEvent.TextOutput.class, first);
            assertEquals("你好", ((RealtimeEvent.TextOutput) first).text());

            RealtimeEvent second = session.receive(Duration.ofSeconds(1));
            assertInstanceOf(RealtimeEvent.Raw.class, second, "不认识的事件不丢，原样交给宿主");
            assertTrue(((RealtimeEvent.Raw) second).json().contains("response.weird.new_thing"));
        }
    }

    @Test
    @DisplayName("这段时间没消息就返回 null（不是异常）")
    void receiveTimesOutQuietly() throws IOException {
        LoopbackTransport transport = new LoopbackTransport();

        try (RealtimeSession session = model(transport).open(RealtimeOptions.defaults(),
                CancellationToken.none())) {
            assertNull(session.receive(Duration.ofMillis(50)));
        }
    }

    @Test
    @DisplayName("关闭后会话不再开着")
    void closingEndsTheSession() throws IOException {
        LoopbackTransport transport = new LoopbackTransport();

        RealtimeSession session = model(transport).open(RealtimeOptions.defaults(),
                CancellationToken.none());
        session.close();

        assertTrue(!session.isOpen());
    }
}
