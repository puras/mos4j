package net.hegq.mos4j.model.protocol.openai.asr;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Source;
import net.hegq.mos4j.model.StatusError;
import net.hegq.mos4j.model.asr.Segment;
import net.hegq.mos4j.model.asr.Transcript;
import net.hegq.mos4j.model.asr.TranscribeModel;
import net.hegq.mos4j.model.chat.EmptyResponseException;
import net.hegq.mos4j.model.protocol.openai.OpenAiConnection;
import net.hegq.mos4j.model.support.FakeModelServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CancellationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * OpenAI 兼容方言 ASR 适配器的守护（本地假端点，不出网）。
 *
 * <p>守三件最容易出错的事：multipart 报文形状、时间戳分段、失败分类。
 */
class OpenAiTranscribeModelTest {

    private FakeModelServer server;

    @BeforeEach
    void startServer() throws Exception {
        server = new FakeModelServer();
    }

    @AfterEach
    void stopServer() {
        server.close();
    }

    private TranscribeModel model() {
        return new OpenAiTranscribeModel(
                OpenAiConnection.of("test-key", server.baseUrl()), "whisper-1");
    }

    @Test
    @DisplayName("出站报文：multipart 带文件部件（文件名 + 类型）+ 模型名 + verbose_json")
    void theRequestIsMultipart() {
        server.respondJson("{\"text\":\"你好\"}");

        model().transcribe(new Source.InMemory("ID3".getBytes(StandardCharsets.UTF_8), "audio/mpeg"));

        String body = new String(server.lastRequestBytes(), StandardCharsets.ISO_8859_1);
        assertTrue(body.contains("Content-Disposition: form-data; name=\"file\"; filename=\"audio.mp3\""), body);
        assertTrue(body.contains("Content-Type: audio/mpeg"), body);
        assertTrue(body.contains("ID3"), body);
        assertTrue(body.contains("name=\"model\""), body);
        assertTrue(body.contains("whisper-1"), body);
        assertTrue(body.contains("name=\"response_format\""), body);
        assertTrue(body.contains("verbose_json"), body);
        assertEquals("/v1/audio/transcriptions", server.lastPath());
        assertEquals("Bearer test-key", server.lastAuthHeader());
        assertTrue(server.lastHeader("content-type").startsWith("multipart/form-data; boundary="),
                server.lastHeader("content-type"));
    }

    @Test
    @DisplayName("路径形态：文件名按宿主给的文件名走")
    void onPathKeepsTheGivenFileName() throws Exception {
        Path file = Path.of("target/asr-test/audio.wav");
        Files.createDirectories(file.getParent());
        Files.write(file, "WAVE".getBytes(StandardCharsets.UTF_8));
        try {
            server.respondJson("{\"text\":\"你好\"}");
            model().transcribe(new Source.OnPath(file, "audio/wav"));
            String body = new String(server.lastRequestBytes(), StandardCharsets.ISO_8859_1);
            assertTrue(body.contains("filename=\"audio.wav\""), body);
            assertTrue(body.contains("Content-Type: audio/wav"), body);
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    @DisplayName("verbose_json：文本 + 时间戳分段都拿得到")
    void verboseJsonIsParsed() {
        server.respondJson("""
                {"task":"transcribe","language":"zh","duration":2.5,
                 "text":"你好世界",
                 "segments":[
                   {"id":0,"seek":0,"start":0.0,"end":1.2,"text":"你好"},
                   {"id":1,"seek":0,"start":1.2,"end":2.5,"text":"世界"}]}
                """);

        Transcript transcript = model().transcribe(
                new Source.InMemory("ID3".getBytes(StandardCharsets.UTF_8), "audio/mpeg"));

        assertEquals("你好世界", transcript.text());
        assertEquals(2, transcript.segments().size());
        Segment first = transcript.segments().get(0);
        assertEquals(0.0, first.startSeconds());
        assertEquals(1.2, first.endSeconds());
        assertEquals("你好", first.text());
        assertNull(transcript.usage(), "这个端点不报 token，用量就该是空而不是假账");
    }

    @Test
    @DisplayName("只有 text 的普通 json 也能用（分段为空）")
    void plainJsonStillWorks() {
        server.respondJson("{\"text\":\"你好\"}");

        Transcript transcript = model().transcribe(
                new Source.InMemory("ID3".getBytes(StandardCharsets.UTF_8), "audio/mpeg"));

        assertEquals("你好", transcript.text());
        assertTrue(transcript.segments().isEmpty());
    }

    @Test
    @DisplayName("空转写 = 坏响应（EmptyResponseException，可重试）")
    void emptyTranscriptIsABadResponse() {
        server.respondJson("{\"text\":\"   \"}");

        assertThrows(EmptyResponseException.class,
                () -> model().transcribe(new Source.InMemory("ID3".getBytes(StandardCharsets.UTF_8), "audio/mpeg")));
    }

    @Test
    @DisplayName("非 2xx → StatusError（带状态码）")
    void httpFailureBecomesStatusError() {
        server.respondStatus(400, "{\"error\":{\"message\":\"invalid file format\"}}");

        StatusError error = assertThrows(StatusError.class,
                () -> model().transcribe(new Source.InMemory("ID3".getBytes(StandardCharsets.UTF_8), "audio/mpeg")));

        assertEquals(400, error.statusCode());
        assertTrue(error.getMessage().contains("invalid file format"), error.getMessage());
    }

    @Test
    @DisplayName("URL 形态 fail-closed（框架不替宿主下载）")
    void urlSourceIsRejected() {
        assertThrows(UnsupportedOperationException.class,
                () -> model().transcribe(new Source.OnUrl(
                        java.net.URI.create("https://example.com/a.wav"), "audio/wav")));
    }

    @Test
    @DisplayName("取消：已取消的令牌不发请求")
    void cancelledTokenStopsTheCall() {
        CancellationToken token = CancellationToken.create();
        token.cancel();

        assertThrows(CancellationException.class,
                () -> model().transcribe(
                        new Source.InMemory("ID3".getBytes(StandardCharsets.UTF_8), "audio/mpeg"), token));
    }

    @Test
    @DisplayName("分段校验：终点早于起点 = 非法")
    void segmentValidationFailsClosed() {
        assertThrows(IllegalArgumentException.class, () -> new Segment(1.0, 0.5, "x"));
        assertThrows(IllegalArgumentException.class, () -> new Segment(-1.0, 0.5, "x"));
    }

    @Test
    @DisplayName("转写结果的段落列表是不可变副本")
    void segmentsAreImmutable() {
        Transcript transcript = new Transcript("你好", null, List.of(new Segment(0, 1, "你好")));
        assertThrows(UnsupportedOperationException.class,
                () -> transcript.segments().add(new Segment(1, 2, "世界")));
    }
}
