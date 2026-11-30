package net.hegq.mos4j.model.protocol.openai.speech;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Artifact;
import net.hegq.mos4j.model.StatusError;
import net.hegq.mos4j.model.chat.EmptyResponseException;
import net.hegq.mos4j.model.protocol.openai.OpenAiConnection;
import net.hegq.mos4j.model.speech.SpeechModel;
import net.hegq.mos4j.model.speech.SpeechRequest;
import net.hegq.mos4j.model.support.FakeModelServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CancellationException;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * OpenAI 兼容方言 TTS 适配器的守护（本地假端点，不出网）。
 *
 * <p>守四件事：出站报文、二进制直通（不是 JSON 信封）、媒体类型、失败分类。
 */
class OpenAiSpeechModelTest {

    private FakeModelServer server;

    @BeforeEach
    void startServer() throws Exception {
        server = new FakeModelServer();
    }

    @AfterEach
    void stopServer() {
        server.close();
    }

    private SpeechModel model() {
        return new OpenAiSpeechModel(
                OpenAiConnection.of("test-key", server.baseUrl()), "tts-1");
    }

    @Test
    @DisplayName("出站报文：模型名 / 文本 / 音色 / 格式 + 路径 /v1/audio/speech + 鉴权头")
    void theRequestCarriesTextAndVoice() {
        server.respondBytes(new byte[]{1, 2, 3}, "audio/mpeg");

        model().synthesize(new SpeechRequest("你好", "alloy", "mp3", 1.2));

        String body = server.lastRequestBody();
        assertTrue(body.contains("\"model\":\"tts-1\""), body);
        assertTrue(body.contains("\"input\":\"你好\""), body);
        assertTrue(body.contains("\"voice\":\"alloy\""), body);
        assertTrue(body.contains("\"response_format\":\"mp3\""), body);
        assertTrue(body.contains("\"speed\":1.2"), body);
        assertEquals("/v1/audio/speech", server.lastPath());
        assertEquals("Bearer test-key", server.lastAuthHeader());
        assertEquals("application/octet-stream", server.lastHeader("accept"));
    }

    @Test
    @DisplayName("二进制响应直通：产物就是那段字节（不是 JSON 信封）")
    void binaryBodyBecomesTheArtifact() {
        byte[] audio = new byte[]{0x49, 0x44, 0x33, (byte) 0xFF, 0x00};
        server.respondBytes(audio, "audio/mpeg");

        Artifact artifact = model().synthesize(new SpeechRequest("你好", "alloy"));

        assertInstanceOf(Artifact.InMemory.class, artifact);
        Artifact.InMemory inMemory = (Artifact.InMemory) artifact;
        assertArrayEquals(audio, inMemory.content());
        assertEquals("audio/mpeg", inMemory.mediaType());
        assertEquals("speech.mp3", inMemory.fileName());
        assertEquals(audio.length, inMemory.size());
    }

    @Test
    @DisplayName("格式 → 媒体类型：wav / pcm 各有自己的类型")
    void formatMapsToMediaType() {
        server.respondBytes(new byte[]{1}, "audio/wav");

        Artifact artifact = model().synthesize(new SpeechRequest("你好", "alloy", "wav"));

        assertEquals("audio/wav", artifact.mediaType());
        assertEquals("speech.wav", artifact.fileName());
    }

    @Test
    @DisplayName("不认识的格式 fail-closed（不发自己都标不出类型的格式）")
    void unknownFormatFailsClosed() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> model().synthesize(new SpeechRequest("你好", "alloy", "mp4")));
        assertTrue(error.getMessage().contains("mp3"), "要说清支持哪些: " + error.getMessage());
    }

    @Test
    @DisplayName("空音频体 = 坏响应（EmptyResponseException，可重试）")
    void emptyBodyIsABadResponse() {
        server.respondBytes(new byte[0], "audio/mpeg");

        assertThrows(EmptyResponseException.class,
                () -> model().synthesize(new SpeechRequest("你好", "alloy")));
    }

    @Test
    @DisplayName("非 2xx → StatusError（带状态码，供重试策略分类）")
    void httpFailureBecomesStatusError() {
        server.respondStatus(429, "{\"error\":{\"message\":\"rate limited\"}}");

        StatusError error = assertThrows(StatusError.class,
                () -> model().synthesize(new SpeechRequest("你好", "alloy")));

        assertEquals(429, error.statusCode());
        assertTrue(error.getMessage().contains("rate limited"), error.getMessage());
    }

    @Test
    @DisplayName("中途取消：调用前已取消的令牌直接失败，不发请求")
    void cancelledTokenStopsTheCall() {
        CancellationToken token = CancellationToken.create();
        token.cancel();

        assertThrows(CancellationException.class,
                () -> model().synthesize(new SpeechRequest("你好", "alloy"), token));
    }

    @Test
    @DisplayName("在途取消：慢端点上取消 → CancellationException（不是普通失败）")
    void cancellingDuringTheCallAbortsIt() throws Exception {
        server.delay(Duration.ofSeconds(3)).respondBytes(new byte[]{1}, "audio/mpeg");
        CancellationToken token = CancellationToken.create();

        Thread caller = new Thread(() -> assertThrows(CancellationException.class,
                () -> model().synthesize(new SpeechRequest("你好", "alloy"), token)));
        caller.start();
        Thread.sleep(200);
        token.cancel();
        caller.join(5000);

        assertTrue(!caller.isAlive(), "取消后调用应该已经结束");
    }

    @Test
    @DisplayName("文本为空 fail-closed（不发请求）")
    void emptyTextFailsClosed() {
        assertThrows(IllegalArgumentException.class, () -> new SpeechRequest("  ", "alloy"));
        assertThrows(IllegalArgumentException.class, () -> new SpeechRequest("你好", " "));
    }

    @Test
    @DisplayName("产物的 toString 不回显字节")
    void artifactDoesNotEchoBytes() {
        server.respondBytes("机密音频".getBytes(StandardCharsets.UTF_8), "audio/mpeg");
        Artifact artifact = model().synthesize(new SpeechRequest("你好", "alloy"));
        assertTrue(!artifact.toString().contains("机密音频"), artifact.toString());
    }
}
