package net.hegq.mos4j.model.assembly;

import net.hegq.mos4j.model.ModelKind;
import net.hegq.mos4j.model.catalog.ModelRegistry;
import net.hegq.mos4j.model.protocol.openai.realtime.OpenAiRealtimeModel;
import net.hegq.mos4j.model.realtime.RealtimeModel;

/**
 * 实时模型的装配工厂：方言 id → 裸模型。
 *
 * <p><b>只装配，不做宿主策略</b>：不读环境变量、不要求密钥、不自动重连。
 * 会话的开关（何时开、断了怎么办）由宿主决定。
 */
public final class RealtimeModels {

    private RealtimeModels() {
    }

    /**
     * 按方言 id 装配裸实时模型。
     *
     * @param dialectId 方言 id（目前只有 {@link ModelSupport#OPENAI}）
     * @param config    连接配置（可空 = 全空）
     * @return 裸模型
     * @throws IllegalArgumentException 方言未知，或该方言不提供实时（fail-closed，带矩阵）
     */
    public static RealtimeModel of(String dialectId, ProviderConfig config) {
        ModelSupport.require(dialectId, ModelKind.REALTIME);
        String dialect = dialectId.trim().toLowerCase(java.util.Locale.ROOT);
        return switch (dialect) {
            case ModelSupport.OPENAI -> ofOpenAI(config);
            default -> throw new IllegalArgumentException("llm: 方言 " + dialect
                    + " 还没有实时适配器（当前矩阵: " + ModelSupport.matrix() + "）");
        };
    }

    /**
     * 装配 OpenAI Realtime 方言的裸模型。
     *
     * @param config 连接配置（可空 = 全空）
     * @return 裸模型
     */
    public static OpenAiRealtimeModel ofOpenAI(ProviderConfig config) {
        ProviderConfig effective = config == null ? new ProviderConfig(null, null, null) : config;
        String model = effective.model() == null || effective.model().isBlank()
                ? OpenAiRealtimeModel.DEFAULT_MODEL : effective.model();
        return new OpenAiRealtimeModel(effective.apiKey(), effective.baseUrl(), model);
    }

    /**
     * 标准注册表：每个真有适配器的方言一个名字 → 工厂。
     *
     * @return 注册表
     */
    public static ModelRegistry<RealtimeModel> standardRegistry() {
        ModelRegistry<RealtimeModel> registry = new ModelRegistry<>();
        for (String dialect : ModelSupport.dialects(ModelKind.REALTIME)) {
            registry.register(dialect, config -> of(dialect, ProviderConfig.from(config)));
        }
        return registry;
    }
}
