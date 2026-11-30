package net.hegq.mos4j.model.rerank;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 重排序契约的守护：查询必在、候选必非空、结果必带原始下标、降序是契约。 */
class RerankContractTest {

    @Test
    @DisplayName("空查询 / 空候选 / 空白候选 fail-closed")
    void badRequestsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new RerankRequest(null, List.of("a"), null));
        assertThrows(IllegalArgumentException.class,
                () -> new RerankRequest("  ", List.of("a"), null));
        assertThrows(IllegalArgumentException.class,
                () -> new RerankRequest("q", null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new RerankRequest("q", List.of(), null));
        assertThrows(IllegalArgumentException.class,
                () -> new RerankRequest("q", Arrays.asList("a", " "), null));
    }

    @Test
    @DisplayName("topN 必须是正数")
    void topNMustBePositive() {
        assertThrows(IllegalArgumentException.class,
                () -> new RerankRequest("q", List.of("a"), 0));
        assertThrows(IllegalArgumentException.class,
                () -> new RerankRequest("q", List.of("a"), -3));
        assertEquals(2, new RerankRequest("q", List.of("a", "b"), 2).topN());
    }

    @Test
    @DisplayName("结果必带原始下标：宿主能把分数贴回自己的数组")
    void resultsCarryTheOriginalIndex() {
        RerankResponse response = new RerankResponse(List.of(
                new RerankResult(3, 0.9, "第三篇"),
                new RerankResult(1, 0.4, "第一篇")), null);

        assertEquals(0.9, response.scoreOf(3).orElseThrow());
        assertEquals(0.4, response.scoreOf(1).orElseThrow());
        assertFalse(response.scoreOf(0).isPresent(), "没被评分的候选没有分数");
        assertEquals(List.of(3, 1), response.order());
    }

    @Test
    @DisplayName("top() 给最相关的一条；空结果时为空")
    void topIsTheMostRelevant() {
        RerankResponse response = new RerankResponse(List.of(
                new RerankResult(0, 0.2, "a"),
                new RerankResult(1, 0.8, "b")), null);

        assertEquals(1, response.top().orElseThrow().index());
        assertTrue(new RerankResponse(List.of(), null).isEmpty());
        assertTrue(new RerankResponse(List.of(), null).top().isEmpty());
    }

    @Test
    @DisplayName("越界下标能自检出来（方言把下标映射错了就是数据损坏）")
    void outOfRangeIsDetectable() {
        RerankResponse response = new RerankResponse(List.of(
                new RerankResult(0, 0.5, "a"),
                new RerankResult(5, 0.4, "b")), null);

        assertEquals(1, response.outOfRangeCount(3));
        assertEquals(0, response.outOfRangeCount(6));
    }

    @Test
    @DisplayName("响应里的 null 结果要炸")
    void nullResultsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new RerankResponse(Arrays.asList((RerankResult) null), null));
    }
}
