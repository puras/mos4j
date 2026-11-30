package net.hegq.mos4j.model.rerank;

/**
 * 一条重排序结果：<b>原始下标</b> + 分数 + 文档原文。
 *
 * <p><b>为什么必须带 {@code index}</b>：结果是按分数降序的，宿主手里的候选数组却是原始顺序。
 * 没有下标，宿主要么按文档字符串反查（同一段文本出现两次就错），要么自己再排一次
 * （分数相同的时候顺序就跟服务端不一致了）。下标是「把分数映射回自己那个数组」的唯一凭据。
 *
 * <p><b>为什么还带 {@code document}</b>：部分方言（Cohere 等）在响应里回显文档原文。
 * 回显了就带上——宿主不必再按下标回查自己的数组就能展示；没回显时为 {@code null}。
 *
 * @param index    候选在请求 {@code documents} 里的原始下标（≥ 0）
 * @param score    相关性分数（越大越相关；不假设区间——各家不统一）
 * @param document 文档原文（可空 = 方言没回显）
 */
public record RerankResult(int index, double score, String document) {

    /**
     * @param index    原始下标（负数 = 非法）
     * @param score    分数
     * @param document 文档原文（空白按「没回显」处理）
     */
    public RerankResult {
        if (index < 0) {
            throw new IllegalArgumentException("llm: 重排序结果的下标不能为负（给的是 " + index + "）");
        }
        if (Double.isNaN(score)) {
            throw new IllegalArgumentException("llm: 重排序结果的分数不能是 NaN（下标 " + index + "）");
        }
        document = document == null || document.isBlank() ? null : document;
    }

    /**
     * 只要下标和分数。
     *
     * @param index 原始下标
     * @param score 分数
     * @return 结果
     */
    public static RerankResult of(int index, double score) {
        return new RerankResult(index, score, null);
    }
}