package net.hegq.mos4j.examples.embedding;

import net.hegq.mos4j.model.StatusError;
import net.hegq.mos4j.model.assembly.EmbeddingModels;
import net.hegq.mos4j.model.assembly.Protocol;
import net.hegq.mos4j.model.assembly.ProviderConfig;
import net.hegq.mos4j.model.assembly.RerankModels;
import net.hegq.mos4j.model.chat.EmptyResponseException;
import net.hegq.mos4j.model.embedding.EmbeddingModel;
import net.hegq.mos4j.model.embedding.EmbeddingRequest;
import net.hegq.mos4j.model.embedding.EmbeddingResponse;
import net.hegq.mos4j.model.rerank.RerankModel;
import net.hegq.mos4j.model.rerank.RerankRequest;
import net.hegq.mos4j.model.rerank.RerankResponse;

/**
 * 嵌入与重排序示例：讲清<b>两个非 chat 族</b>的装配与调用口径。
 *
 * <p>三件要看见的事：
 * <ol>
 *   <li><b>批量顺序即语义</b>：第 i 个向量就是第 i 段文本的。服务端乱序返回时，
 *       框架按 {@code index} 归位——错配是静默的（向量本身看不出对错），所以这件事
 *       由框架保证，示例只管按顺序取。</li>
 *   <li><b>维度透传</b>：{@code dimensions} 原样发给服务端（Matryoshka 截断在服务端做），
 *       本地不截断——本地截断等于改了模型语义。</li>
 *   <li><b>下标映射</b>：rerank 的结果带原始下标，宿主把分数贴回自己的候选数组
 *       （{@link #scoresByOriginalIndex}）。没有下标就只能按文本反查——同一段文本
 *       出现两次就错。</li>
 * </ol>
 *
 * <p><b>失败要分类，不要一刀切</b>：{@link #classify(Throwable)} 把失败分成
 * 「可重试」与「别重试」两类——429 / 5xx / 空响应值得重试，4xx 重试只是白花配额。
 */
public final class EmbeddingExample {

    private EmbeddingExample() {
    }

    /**
     * 主程序：跑一遍「嵌一批文本 → 重排候选 → 打印结论」。
     *
     * @param args 不用
     */
    public static void main(String[] args) {
        EmbeddingModel embedding = embeddingModel();
        RerankModel rerank = rerankModel();

        try {
            embedBatch(embedding);
            rerankCandidates(rerank);
        } catch (RuntimeException error) {
            System.out.println("[失败] " + classify(error) + "：" + error.getMessage());
        }
    }

    /**
     * 装配嵌入模型（裸模型：不带重试 / 超时装饰器——那些是宿主的决定）。
     *
     * @return 嵌入模型
     */
    public static EmbeddingModel embeddingModel() {
        return EmbeddingModels.of(Protocol.fromId(EmbeddingConfig.EMBEDDING_DIALECT),
                new ProviderConfig(EmbeddingConfig.EMBEDDING_API_KEY,
                        EmbeddingConfig.EMBEDDING_BASE_URL,
                        EmbeddingConfig.EMBEDDING_MODEL));
    }

    /**
     * 装配重排序模型（Cohere 风格方言：它没有 chat 面，不在 {@code Protocol} 枚举里）。
     *
     * @return 重排序模型
     */
    public static RerankModel rerankModel() {
        return RerankModels.of(EmbeddingConfig.RERANK_DIALECT,
                new ProviderConfig(EmbeddingConfig.RERANK_API_KEY,
                        EmbeddingConfig.RERANK_BASE_URL,
                        EmbeddingConfig.RERANK_MODEL));
    }

    /**
     * 嵌一批文本并打印（按请求顺序）。
     *
     * @param embedding 嵌入模型
     */
    public static void embedBatch(EmbeddingModel embedding) {
        EmbeddingResponse response = embedding.embed(EmbeddingRequest.of(EmbeddingConfig.TEXTS));

        System.out.println("[嵌入] " + response.size() + " 段文本 → "
                + response.dimension() + " 维向量（模型: " + response.model() + "）");
        for (int i = 0; i < response.size(); i++) {
            float[] vector = response.vector(i);
            System.out.println("  [" + i + "] " + EmbeddingConfig.TEXTS.get(i)
                    + " → " + vector[0] + ", " + vector[1] + ", …");
        }
    }

    /**
     * 重排候选并打印（分数贴回原始下标）。
     *
     * @param rerank 重排序模型
     */
    public static void rerankCandidates(RerankModel rerank) {
        RerankResponse response = rerank.rerank(RerankRequest.of(
                EmbeddingConfig.QUERY, EmbeddingConfig.CANDIDATES, EmbeddingConfig.TOP_N));

        System.out.println("[重排] 查询「" + EmbeddingConfig.QUERY + "」→ "
                + response.size() + "/" + EmbeddingConfig.CANDIDATES.size() + " 条");
        for (Integer index : response.order()) {
            System.out.println("  [" + index + "] " + EmbeddingConfig.CANDIDATES.get(index)
                    + "（分数 " + response.scoreOf(index).orElse(0d) + "）");
        }
        double[] scores = scoresByOriginalIndex(response, EmbeddingConfig.CANDIDATES.size());
        StringBuilder line = new StringBuilder("  按原始顺序的分数:");
        for (double score : scores) {
            line.append(' ').append(score);
        }
        System.out.println(line);
    }

    /**
     * 把分数贴回<b>原始顺序</b>的候选数组。
     *
     * <p>下标越界说明方言把结果映射错了（数据损坏），这时直接失败——默默丢掉越界的
     * 那条会让宿主拿着一份「看着完整」的分数数组做决策。
     *
     * @param response      重排序响应
     * @param documentCount 候选篇数
     * @return 长度 = 候选篇数的分数数组（没被评分的候选为 0）
     */
    public static double[] scoresByOriginalIndex(RerankResponse response, int documentCount) {
        if (response.outOfRangeCount(documentCount) > 0) {
            throw new IllegalStateException("重排序结果里有越界下标，贴不回候选数组");
        }
        double[] scores = new double[documentCount];
        for (int i = 0; i < documentCount; i++) {
            scores[i] = response.scoreOf(i).orElse(0d);
        }
        return scores;
    }

    /**
     * 失败分类：可重试 / 别重试。
     *
     * <p>429 与 5xx 是服务端暂时扛不住（换个时间点可能就好）；4xx 是请求本身有问题
     * （重试只是白花配额）；空响应是瞬时故障（值得重试）。
     *
     * @param error 失败
     * @return 分类结论（人读）
     */
    public static String classify(Throwable error) {
        if (error instanceof EmptyResponseException) {
            return "可重试（空响应：服务端没给出可用结果）";
        }
        int status = StatusError.statusCodeOf(error);
        if (status == 429) {
            return "可重试（被限流：HTTP 429）";
        }
        if (status >= 500) {
            return "可重试（服务端错误：HTTP " + status + "）";
        }
        if (status >= 400) {
            return "别重试（请求有问题：HTTP " + status + "）";
        }
        return "别重试（" + error.getClass().getSimpleName() + "）";
    }
}
