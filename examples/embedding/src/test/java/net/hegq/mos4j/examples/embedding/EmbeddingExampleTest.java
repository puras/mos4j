package net.hegq.mos4j.examples.embedding;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.StatusError;
import net.hegq.mos4j.model.chat.EmptyResponseException;
import net.hegq.mos4j.model.embedding.EmbeddingModel;
import net.hegq.mos4j.model.embedding.EmbeddingRequest;
import net.hegq.mos4j.model.embedding.EmbeddingResponse;
import net.hegq.mos4j.model.rerank.RerankModel;
import net.hegq.mos4j.model.rerank.RerankRequest;
import net.hegq.mos4j.model.rerank.RerankResponse;
import net.hegq.mos4j.model.rerank.RerankResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 嵌入示例的守护（不碰网络：替身模型真跑一遍宿主要做的那几步）。
 *
 * <p>示例的价值在宿主的用法上——把分数贴回自己的数组、把失败分成可重试与别重试。
 * 这两步是这个示例唯一会写错的地方，所以用例守它们。
 */
class EmbeddingExampleTest {

    /** 固定向量的嵌入替身。 */
    private static class StubEmbedding implements EmbeddingModel {
        @Override
        public String provider() {
            return "stub";
        }

        @Override
        public EmbeddingResponse embed(EmbeddingRequest request, CancellationToken cancellation) {
            float[][] vectors = new float[request.size()][];
            for (int i = 0; i < vectors.length; i++) {
                vectors[i] = new float[]{i + 1f, 0.5f};
            }
            return new EmbeddingResponse(List.of(vectors), null, "stub-embed");
        }
    }

    /** 固定分数的重排序替身（按原始下标给分，顺序故意打乱）。 */
    private static class StubRerank implements RerankModel {
        @Override
        public String provider() {
            return "stub";
        }

        @Override
        public RerankResponse rerank(RerankRequest request, CancellationToken cancellation) {
            return new RerankResponse(List.of(
                    new RerankResult(2, 0.9, "第三篇"),
                    new RerankResult(0, 0.3, "第一篇")), null);
        }
    }

    @Test
    @DisplayName("批量嵌入：向量按请求顺序一一对应")
    void embeddedVectorsFollowTheRequestOrder() {
        EmbeddingResponse response = new StubEmbedding().embed(
                EmbeddingRequest.of(List.of("甲", "乙")));

        assertEquals(2, response.size());
        assertArrayEquals(new float[]{1f, 0.5f}, response.vector(0));
        assertArrayEquals(new float[]{2f, 0.5f}, response.vector(1));
    }

    @Test
    @DisplayName("重排序：分数能贴回原始顺序的候选数组")
    void scoresArePlacedBackByOriginalIndex() {
        RerankResponse response = new StubRerank().rerank(
                RerankRequest.of("查询", List.of("甲", "乙", "丙")));

        double[] scores = EmbeddingExample.scoresByOriginalIndex(response, 3);

        assertArrayEquals(new double[]{0.3, 0.0, 0.9}, scores,
                "没被评分的候选是 0，被评分的按原始下标落位");
    }

    @Test
    @DisplayName("越界下标直接失败（默默丢掉会让宿主拿着半份分数做决策）")
    void anOutOfRangeIndexFails() {
        RerankResponse response = new RerankResponse(
                List.of(new RerankResult(9, 0.5, "越界")), null);

        assertThrows(IllegalStateException.class,
                () -> EmbeddingExample.scoresByOriginalIndex(response, 3));
    }

    @Test
    @DisplayName("失败分类：429 / 5xx / 空响应可重试，4xx 别重试")
    void failuresAreClassified() {
        assertTrue(EmbeddingExample.classify(new StatusError("openai", 429, "慢一点"))
                .startsWith("可重试"), "限流值得重试");
        assertTrue(EmbeddingExample.classify(new StatusError("openai", 503, "扛不住"))
                .startsWith("可重试"), "服务端错误值得重试");
        assertTrue(EmbeddingExample.classify(new EmptyResponseException())
                .startsWith("可重试"), "空响应是瞬时故障");
        assertTrue(EmbeddingExample.classify(new StatusError("openai", 400, "参数错了"))
                .startsWith("别重试"), "请求本身有问题，重试只是白花配额");
        assertTrue(EmbeddingExample.classify(new IllegalStateException("别的错"))
                .startsWith("别重试"), "认不出来的失败不乱重试");
    }
}
