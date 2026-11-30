package net.hegq.mos4j.model.assembly;

import net.hegq.mos4j.model.ModelKind;
import net.hegq.mos4j.model.catalog.ModelRegistry;
import net.hegq.mos4j.model.protocol.cohere.CohereConfig;
import net.hegq.mos4j.model.protocol.cohere.rerank.CohereRerankModel;
import net.hegq.mos4j.model.rerank.RerankModel;

/**
 * 重排序模型的装配工厂：方言 id → 裸模型。
 *
 * <p><b>为什么入口按方言 id（字符串）而不是 {@link Protocol}</b>：rerank 唯一现实的口径是
 * Cohere 风格 {@code /rerank}，而 {@code cohere} 没有 chat 面，进不了 {@link Protocol}
 * （那个枚举同时是 SDK 门面的授权清单：门面只会「按协议装 chat 模型」）。
 * 于是方言 id 的真源落在 {@link ModelSupport}，这里的 {@code of(dialectId, …)} 与它对齐。
 *
 * <p><b>为什么还留一个 {@link #ofCohere(ProviderConfig)}</b>：协议在编译期就写死时（绝大多数
 * 宿主都是这样），直白的方法名比字符串 id 好读，也让 IDE 的「找引用」能用；
 * 方言来自配置时走 {@link #of(String, ProviderConfig)}。
 */
public final class RerankModels {

    private RerankModels() {
    }

    /**
     * 按方言 id 装配裸 rerank 模型。
     *
     * @param dialectId 方言 id（目前只有 {@link ModelSupport#COHERE}）
     * @param config    连接配置（可空 = 全空）
     * @return 裸模型
     * @throws IllegalArgumentException 方言未知，或该方言不提供 rerank（fail-closed，带矩阵）
     */
    public static RerankModel of(String dialectId, ProviderConfig config) {
        ModelSupport.require(dialectId, ModelKind.RERANK);
        String dialect = dialectId.trim().toLowerCase(java.util.Locale.ROOT);
        return switch (dialect) {
            case ModelSupport.COHERE -> ofCohere(config);
            default -> throw new IllegalArgumentException("llm: 方言 " + dialect
                    + " 还没有 rerank 适配器（当前矩阵: " + ModelSupport.matrix() + "）");
        };
    }

    /**
     * 装配 Cohere 风格方言的裸 rerank 模型。
     *
     * @param config 连接配置（可空 = 全空）
     * @return 裸模型
     */
    public static CohereRerankModel ofCohere(ProviderConfig config) {
        ProviderConfig effective = config == null ? new ProviderConfig(null, null, null) : config;
        return new CohereRerankModel(CohereConfig.of(effective.apiKey(), effective.baseUrl(),
                effective.model()));
    }

    /**
     * 标准注册表：{@code cohere} 一个名字 → 工厂。
     *
     * @return 注册表
     */
    public static ModelRegistry<RerankModel> standardRegistry() {
        ModelRegistry<RerankModel> registry = new ModelRegistry<>();
        for (String dialect : ModelSupport.dialects(ModelKind.RERANK)) {
            registry.register(dialect, config -> of(dialect, ProviderConfig.from(config)));
        }
        return registry;
    }
}