package net.hegq.mos4j.model.protocol.cohere.rerank;

import net.hegq.mos4j.model.StatusError;
import net.hegq.mos4j.model.protocol.cohere.CohereConfig;
import net.hegq.mos4j.model.rerank.RerankModel;
import net.hegq.mos4j.model.rerank.RerankRequest;
import net.hegq.mos4j.model.rerank.RerankResponse;
import net.hegq.mos4j.model.support.FakeModelServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Cohere 风格 {@code /rerank} 适配器的守护（本地假端点，不出网）。
 *
 * <p>守三件事：<b>下标对位</b>、<b>降序是契约</b>、<b>失败分类</b>。
 */
class CohereRerankModelTest {

    private FakeModelServer server;

    @BeforeEach
    void startServer() throws Exception {
        server = new FakeModelServer();
    }

    @AfterEach
    void stopServer() {
        server.close();
    }

    private RerankModel model() {
        return new CohereRerankModel(
                CohereConfig.of("test-key", server.baseUrl(), "rerank-v3.5"));
    }

    @Test
    @DisplayName("出站报文：查询 + 候选 + top_n + 模型名 + 鉴权头")
    void theRequestCarriesQueryAndDocuments() {
        server.respondJson("{\"results\":[]}");

        model().rerank(RerankRequest.of("查询", List.of("甲文", "乙文"), 1));

        String body = server.lastRequestBody();
        assertTrue(body.contains("\"query\":\"查询\""), "要带查询: " + body);
        assertTrue(body.contains("\"documents\":[\"甲文\",\"乙文\"]"), "要带候选原文: " + body);
        assertTrue(body.contains("\"top_n\":1"), "要带 top_n: " + body);
        assertTrue(body.contains("\"model\":\"rerank-v3.5\""), "要带模型名: " + body);
        assertEquals("/v1/rerank", server.lastPath());
        assertEquals("Bearer test-key", server.lastAuthHeader());
    }

    @Test
    @DisplayName("结果按分数降序，且带原始下标（宿主能把分数贴回自己的数组）")
    void resultsAreSortedAndCarryTheOriginalIndex() {
        server.respondJson("""
                {"results":[
                  {"index":0,"relevance_score":0.20,"document":{"text":"甲文"}},
                  {"index":2,"relevance_score":0.95,"document":{"text":"丙文"}},
                  {"index":1,"relevance_score":0.50,"document":{"text":"乙文"}}]}
                """);

        RerankResponse response = model().rerank(
                RerankRequest.of("查询", List.of("甲文", "乙文", "丙文")));

        assertEquals(List.of(2, 1, 0), response.order(), "第一个必须是最相关的");
        assertEquals(0.95, response.scoreOf(2).orElseThrow());
        assertEquals("丙文", response.results().get(0).document());
    }

    @Test
    @DisplayName("topN 本地再截一次（网关忽略 top_n 时，宿主也不该收到更多）")
    void topNIsEnforcedLocally() {
        server.respondJson("""
                {"results":[
                  {"index":0,"relevance_score":0.9},
                  {"index":1,"relevance_score":0.8},
                  {"index":2,"relevance_score":0.7}]}
                """);

        RerankResponse response = model().rerank(
                RerankRequest.of("查询", List.of("甲文", "乙文", "丙文"), 2));

        assertEquals(2, response.size());
        assertEquals(List.of(0, 1), response.order());
    }

    @Test
    @DisplayName("下标越界要直接失败（贴不回自己的数组 = 数据损坏）")
    void anOutOfRangeIndexFails() {
        server.respondJson("{\"results\":[{\"index\":9,\"relevance_score\":0.9}]}");

        assertThrows(IllegalStateException.class,
                () -> model().rerank(RerankRequest.of("查询", List.of("甲文"))));
    }

    @Test
    @DisplayName("没有一条相关 = 空结果（不是错误）")
    void anEmptyResultIsLegal() {
        server.respondJson("{\"results\":[]}");

        RerankResponse response = model().rerank(RerankRequest.of("查询", List.of("甲文")));

        assertTrue(response.isEmpty());
        assertTrue(response.top().isEmpty());
    }

    @Test
    @DisplayName("非 2xx → StatusError（带状态码，重试策略据此分类）")
    void aFailureBecomesStatusError() {
        server.respondStatus(503, "{\"message\":\"upstream busy\"}");

        StatusError error = assertThrows(StatusError.class,
                () -> model().rerank(RerankRequest.of("查询", List.of("甲文"))));

        assertEquals(503, error.statusCode());
        assertEquals("cohere", error.provider());
        assertTrue(error.getMessage().contains("upstream busy"), "要带服务端给的原因: " + error.getMessage());
    }

    @Test
    @DisplayName("用量：优先 token 口径，退回计费单位；输出侧恒为 0")
    void usageIsNormalized() {
        server.respondJson("""
                {"results":[{"index":0,"relevance_score":0.9}],
                 "meta":{"tokens":{"input_tokens":12}}}
                """);

        RerankResponse response = model().rerank(RerankRequest.of("查询", List.of("甲文")));

        assertEquals(12, response.usage().promptTokens());
        assertEquals(0, response.usage().completionTokens());
        assertEquals(12, response.usage().totalTokens());
    }

    @Test
    @DisplayName("只有计费单位时也报用量（别报一个看起来像 token 的 0）")
    void billedUnitsAreReportedAsUsage() {
        server.respondJson("""
                {"results":[{"index":0,"relevance_score":0.9}],
                 "meta":{"billed_units":{"search_units":1}}}
                """);

        RerankResponse response = model().rerank(RerankRequest.of("查询", List.of("甲文")));

        assertEquals(1, response.usage().promptTokens());
        assertEquals(1, response.usage().totalTokens());
    }

    @Test
    @DisplayName("服务端没报用量时用量为空")
    void aMissingUsageStaysNull() {
        server.respondJson("{\"results\":[{\"index\":0,\"relevance_score\":0.9}]}");

        RerankResponse response = model().rerank(RerankRequest.of("查询", List.of("甲文")));

        assertNull(response.usage());
    }

    @Test
    @DisplayName("provider 报方言 id（与矩阵里的方言 id 同源）")
    void providerIsTheDialectId() {
        assertEquals("cohere", model().provider());
    }
}
