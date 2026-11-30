package net.hegq.mos4j.model.protocol.openai.embedding;

import net.hegq.mos4j.model.StatusError;
import net.hegq.mos4j.model.chat.EmptyResponseException;
import net.hegq.mos4j.model.embedding.EmbeddingModel;
import net.hegq.mos4j.model.embedding.EmbeddingRequest;
import net.hegq.mos4j.model.embedding.EmbeddingResponse;
import net.hegq.mos4j.model.protocol.openai.OpenAiConnection;
import net.hegq.mos4j.model.support.FakeModelServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * OpenAI 兼容方言 embedding 适配器的守护（本地假端点，不出网）。
 *
 * <p>守三件最容易出错的事：<b>批量顺序</b>、<b>维度透传</b>、<b>失败分类</b>。
 */
class OpenAiEmbeddingModelTest {

    private FakeModelServer server;

    @BeforeEach
    void startServer() throws Exception {
        server = new FakeModelServer();
    }

    @AfterEach
    void stopServer() {
        server.close();
    }

    private EmbeddingModel model() {
        return new OpenAiEmbeddingModel(
                OpenAiConnection.of("test-key", server.baseUrl()), "text-embedding-3-small");
    }

    @Test
    @DisplayName("出站报文：模型名 + 批量文本按原顺序 + 路径 /v1/embeddings + 鉴权头")
    void theRequestCarriesTheBatchInOrder() {
        server.respondJson("""
                {"object":"list","data":[
                  {"index":0,"embedding":[0.1,0.2]},
                  {"index":1,"embedding":[0.3,0.4]}],
                 "model":"text-embedding-3-small",
                 "usage":{"prompt_tokens":6,"total_tokens":6}}
                """);

        model().embed(EmbeddingRequest.of(List.of("第一段", "第二段")));

        String body = server.lastRequestBody();
        assertTrue(body.contains("\"model\":\"text-embedding-3-small\""), "要带模型名: " + body);
        assertTrue(body.contains("[\"第一段\",\"第二段\"]"), "批量文本要按原顺序: " + body);
        assertEquals("/v1/embeddings", server.lastPath());
        assertEquals("Bearer test-key", server.lastAuthHeader());
    }

    @Test
    @DisplayName("维度与编码格式透传（本地不截断——前 k 维不是「小模型」）")
    void dimensionsAndFormatArePassedThrough() {
        server.respondJson("{\"data\":[{\"index\":0,\"embedding\":[0.1]}]}");

        model().embed(new EmbeddingRequest(List.of("一段"), 256, EmbeddingRequest.FORMAT_FLOAT));

        String body = server.lastRequestBody();
        assertTrue(body.contains("\"dimensions\":256"), "维度要透传: " + body);
        assertTrue(body.contains("\"encoding_format\":\"float\""), "编码格式要透传: " + body);
    }

    @Test
    @DisplayName("服务端乱序返回时按 index 归位（第 i 个向量就是第 i 段文本的）")
    void shuffledResultsArePlacedByIndex() {
        server.respondJson("""
                {"data":[
                  {"index":2,"embedding":[0.3,0.4]},
                  {"index":0,"embedding":[0.1,0.2]},
                  {"index":1,"embedding":[0.5,0.6]}]}
                """);

        EmbeddingResponse response = model().embed(EmbeddingRequest.of(List.of("甲", "乙", "丙")));

        assertArrayEquals(new float[]{0.1f, 0.2f}, response.vector(0));
        assertArrayEquals(new float[]{0.5f, 0.6f}, response.vector(1));
        assertArrayEquals(new float[]{0.3f, 0.4f}, response.vector(2));
    }

    @Test
    @DisplayName("base64 线格式能解出 float32 小端向量")
    void base64IsDecoded() {
        float[] expected = {1.5f, -2.25f, 0f};
        byte[] bytes = new byte[expected.length * Float.BYTES];
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().put(expected);
        String encoded = Base64.getEncoder().encodeToString(bytes);
        server.respondJson("{\"data\":[{\"index\":0,\"embedding\":\"" + encoded + "\"}]}");

        EmbeddingResponse response = model().embed(
                new EmbeddingRequest(List.of("一段"), null, EmbeddingRequest.FORMAT_BASE64));

        assertArrayEquals(expected, response.vector(0));
    }

    @Test
    @DisplayName("未知字段不丢（服务端加字段不该让解析炸掉）")
    void unknownFieldsAreIgnored() {
        server.respondJson("""
                {"object":"list","unknown_root":{"a":1},
                 "data":[{"index":0,"embedding":[0.1],"unknown_item":true}],
                 "model":"text-embedding-3-small"}
                """);

        EmbeddingResponse response = model().embed(EmbeddingRequest.of("一段"));

        assertEquals(1, response.size());
        assertEquals("text-embedding-3-small", response.model());
    }

    @Test
    @DisplayName("维度为 0 的向量 = 坏响应（翻成 EmptyResponseException，值得重试）")
    void aZeroDimensionVectorIsABadResponse() {
        server.respondJson("{\"data\":[{\"index\":0,\"embedding\":[]}]}");

        assertThrows(EmptyResponseException.class,
                () -> model().embed(EmbeddingRequest.of("一段")));
    }

    @Test
    @DisplayName("空响应体 = 坏响应（翻成 EmptyResponseException）")
    void anEmptyDataListIsABadResponse() {
        server.respondJson("{\"data\":[]}");

        assertThrows(EmptyResponseException.class,
                () -> model().embed(EmbeddingRequest.of("一段")));
    }

    @Test
    @DisplayName("条数对不上要直接失败（按顺序硬塞会让第 i 段拿到别人的向量）")
    void aMismatchedCountFails() {
        server.respondJson("{\"data\":[{\"index\":0,\"embedding\":[0.1]}]}");

        assertThrows(IllegalStateException.class,
                () -> model().embed(EmbeddingRequest.of(List.of("甲", "乙"))));
    }

    @Test
    @DisplayName("非 2xx → StatusError（带状态码，重试策略据此分类）")
    void aFailureBecomesStatusError() {
        server.respondStatus(429, "{\"error\":{\"message\":\"rate limited\"}}");

        StatusError error = assertThrows(StatusError.class,
                () -> model().embed(EmbeddingRequest.of("一段")));

        assertEquals(429, error.statusCode());
        assertEquals("openai", error.provider());
        assertTrue(error.getMessage().contains("rate limited"), "要带服务端给的原因: " + error.getMessage());
        assertEquals(429, StatusError.statusCodeOf(error));
    }

    @Test
    @DisplayName("用量归一口径：输入侧计数，输出侧恒为 0（不造 EmbeddingUsage）")
    void usageIsNormalized() {
        server.respondJson("""
                {"data":[{"index":0,"embedding":[0.1]}],
                 "usage":{"prompt_tokens":11,"total_tokens":11}}
                """);

        EmbeddingResponse response = model().embed(EmbeddingRequest.of("一段"));

        assertEquals(11, response.usage().promptTokens());
        assertEquals(11, response.usage().freshInput());
        assertEquals(0, response.usage().completionTokens());
        assertEquals(11, response.usage().totalTokens());
    }

    @Test
    @DisplayName("服务端没报用量时用量为空（不编一个 0 出来）")
    void aMissingUsageStaysNull() {
        server.respondJson("{\"data\":[{\"index\":0,\"embedding\":[0.1]}]}");

        EmbeddingResponse response = model().embed(EmbeddingRequest.of("一段"));

        assertNull(response.usage());
    }

    @Test
    @DisplayName("provider 报方言 id（与注册表名字、矩阵里的方言 id 同源）")
    void providerIsTheDialectId() {
        assertEquals("openai", model().provider());
    }
}
