package net.hegq.mos4j.examples.embedding;

import java.util.List;

/**
 * 嵌入示例的配置：全是 Java 常量（取值顺序 = 常量 → 环境变量 → 协议缺省）。
 *
 * <p><b>为什么示例不读 .env</b>：宿主给什么就是什么。示例要做的是把「装配 + 调用」
 * 讲清楚，不是替宿主做配置策略——策略住在门面（{@code Mos4j.defaultModel()}）那一层。
 * 这里读的几个环境变量只是「让示例能真跑」的最小便利，不是 SDK 的读法。
 */
public final class EmbeddingConfig {

    /** 嵌入方言（OpenAI 兼容：{@code /embeddings}）。 */
    public static final String EMBEDDING_DIALECT = "openai";

    /** 重排序方言（Cohere 风格：{@code /rerank}）。 */
    public static final String RERANK_DIALECT = "cohere";

    /** 嵌入密钥（可空 = 无鉴权的本地网关）。 */
    public static final String EMBEDDING_API_KEY = System.getenv("OPENAI_API_KEY");

    /** 嵌入基址（可空 = 协议缺省）。 */
    public static final String EMBEDDING_BASE_URL = System.getenv("OPENAI_BASE_URL");

    /** 嵌入模型名（可空 = 协议在该 kind 上的缺省名）。 */
    public static final String EMBEDDING_MODEL = System.getenv("OPENAI_EMBEDDING_MODEL");

    /** 重排序密钥（可空 = 无鉴权的本地网关）。 */
    public static final String RERANK_API_KEY = System.getenv("COHERE_API_KEY");

    /** 重排序基址（可空 = 协议缺省）。 */
    public static final String RERANK_BASE_URL = System.getenv("COHERE_BASE_URL");

    /** 重排序模型名（可空 = 交给服务端缺省）。 */
    public static final String RERANK_MODEL = System.getenv("COHERE_RERANK_MODEL");

    /** 要嵌入的文本（批量：顺序即语义，见 {@code EmbeddingExample}）。 */
    public static final List<String> TEXTS = List.of(
            "天空为什么是蓝色的",
            "红烧肉怎么做才不腻",
            "今天适合出门散步吗");

    /** 重排序的查询。 */
    public static final String QUERY = "怎么做红烧肉";

    /** 重排序的候选（原文数组的顺序就是下标的含义）。 */
    public static final List<String> CANDIDATES = List.of(
            "红烧肉要先焯水去腥",
            "天空的散射让海水看起来更蓝",
            "炒糖色时注意火候",
            "散步要看天气预报");

    /** 要重排前几条（截断在排序之后：最相关的 N 条）。 */
    public static final int TOP_N = 2;

    private EmbeddingConfig() {
    }
}
