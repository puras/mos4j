package net.hegq.mos4j.model.assembly;

import net.hegq.mos4j.model.ModelKind;
import net.hegq.mos4j.model.catalog.ModelRegistry;
import net.hegq.mos4j.model.embedding.EmbeddingModel;
import net.hegq.mos4j.model.protocol.openai.OpenAiConnection;
import net.hegq.mos4j.model.protocol.openai.embedding.OpenAiEmbeddingModel;

/**
 * 嵌入模型的装配工厂：协议 → 裸模型（与 {@link ChatModels} 平级，互不依赖）。
 *
 * <p><b>为什么按族分文件，而不是一个 {@code Models.of(kind, …)}</b>：各族的构造参数不同
 * （chat 的 Gemini 有 {@code requireFinish} 逃生阀、rerank 要方言 id、将来图像要轮询配置）。
 * 合成一个全 kind 入口只有两条路：返回 {@code Model}（调用方全部强转）或者上泛型体操
 * （读的人看不懂）。跨族统一在<b>口径</b>上（同一套改名规则 {@code ofXxx} / {@code of(...)}、
 * 同一套 fail-closed），不在签名上。
 *
 * <p><b>只装配，不做宿主策略</b>：不读环境变量、不要求密钥、不装装饰器。
 *
 * <p><b>未支持的组合在装配期失败</b>：{@code anthropic} / {@code gemini} 目前没有 embedding
 * 适配器，{@link #of(Protocol, ProviderConfig)} 会 fail-closed 并列出
 * {@link ModelSupport#matrix() 支持矩阵}——而不是等到运行时 404。
 */
public final class EmbeddingModels {

    private EmbeddingModels() {
    }

    /**
     * 按协议装配裸 embedding 模型。
     *
     * @param protocol 协议
     * @param config   连接配置（可空 = 全空：基址与模型名走协议缺省，密钥不带）
     * @return 裸模型（不带装饰器）
     * @throws IllegalArgumentException 协议为空，或该协议不支持 embedding（fail-closed，带矩阵）
     */
    public static EmbeddingModel of(Protocol protocol, ProviderConfig config) {
        if (protocol == null) {
            throw new IllegalArgumentException("llm: 协议不能为空");
        }
        ModelSupport.require(protocol.id(), ModelKind.EMBEDDING);
        return switch (protocol) {
            case OPENAI -> ofOpenAI(config);
            // 反例写在这里：新增 embedding 方言时，编译器会强制你在 matrix 与这里各补一格。
            case ANTHROPIC, GEMINI -> throw new IllegalArgumentException(
                    "llm: " + protocol.id() + " 方言还没有 embedding 适配器（当前矩阵: "
                            + ModelSupport.matrix() + "）");
        };
    }

    /**
     * 装配 OpenAI 兼容方言的裸 embedding 模型。
     *
     * @param config 连接配置（可空 = 全空）
     * @return 裸模型
     */
    public static OpenAiEmbeddingModel ofOpenAI(ProviderConfig config) {
        ProviderConfig effective = config == null ? new ProviderConfig(null, null, null) : config;
        OpenAiConnection connection = OpenAiConnection.of(effective.apiKey(), effective.baseUrl());
        return new OpenAiEmbeddingModel(connection, modelName(effective, Protocol.OPENAI));
    }

    /**
     * 标准注册表：{@code openai} 一个名字 → 工厂。
     *
     * <p>名字只登记<b>真做了适配器</b>的方言：注册表里出现一个「名字在、一创建就抛」的项，
     * 等于把装配期错误推到了运行期。
     *
     * @return 注册表
     */
    public static ModelRegistry<EmbeddingModel> standardRegistry() {
        ModelRegistry<EmbeddingModel> registry = new ModelRegistry<>();
        for (Protocol protocol : Protocol.values()) {
            if (!ModelSupport.supports(protocol.id(), ModelKind.EMBEDDING)) {
                continue;
            }
            registry.register(protocol.id(), config -> of(protocol, ProviderConfig.from(config)));
        }
        return registry;
    }

    /** 模型名：宿主给了就用，没给（或只给空白）就用协议在该 kind 上的缺省名。 */
    private static String modelName(ProviderConfig config, Protocol protocol) {
        String name = config.model();
        return name == null || name.isBlank()
                ? protocol.defaultModel(ModelKind.EMBEDDING) : name;
    }
}