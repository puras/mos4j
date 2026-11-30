package net.hegq.mos4j.model.assembly;

import net.hegq.mos4j.model.ModelKind;
import net.hegq.mos4j.model.catalog.ModelRegistry;
import net.hegq.mos4j.model.protocol.dashscope.DashScopeConnection;
import net.hegq.mos4j.model.protocol.dashscope.video.DashScopeVideoModel;
import net.hegq.mos4j.model.video.VideoModel;

/**
 * 视频模型的装配工厂：方言 id → 裸模型。
 *
 * <p><b>只装配，不做宿主策略</b>：不读环境变量、不要求密钥、不自动轮询
 * （轮询是宿主的事——见 {@link net.hegq.mos4j.model.TaskWatcher}）。
 */
public final class VideoModels {

    private VideoModels() {
    }

    /**
     * 按方言 id 装配裸视频模型。
     *
     * @param dialectId 方言 id（目前只有 {@link ModelSupport#DASHSCOPE}）
     * @param config    连接配置（可空 = 全空）
     * @return 裸模型（不带装饰器）
     * @throws IllegalArgumentException 方言未知，或该方言不提供视频（fail-closed，带矩阵）
     */
    public static VideoModel of(String dialectId, ProviderConfig config) {
        ModelSupport.require(dialectId, ModelKind.VIDEO);
        String dialect = dialectId.trim().toLowerCase(java.util.Locale.ROOT);
        return switch (dialect) {
            case ModelSupport.DASHSCOPE -> ofDashScope(config);
            default -> throw new IllegalArgumentException("llm: 方言 " + dialect
                    + " 还没有视频适配器（当前矩阵: " + ModelSupport.matrix() + "）");
        };
    }

    /**
     * 装配百炼原生方言的裸视频模型。
     *
     * @param config 连接配置（可空 = 全空）
     * @return 裸模型
     */
    public static DashScopeVideoModel ofDashScope(ProviderConfig config) {
        ProviderConfig effective = config == null ? new ProviderConfig(null, null, null) : config;
        DashScopeConnection connection =
                DashScopeConnection.of(effective.apiKey(), effective.baseUrl());
        return new DashScopeVideoModel(connection, modelName(effective));
    }

    /**
     * 标准注册表：每个真有适配器的方言一个名字 → 工厂。
     *
     * @return 注册表
     */
    public static ModelRegistry<VideoModel> standardRegistry() {
        ModelRegistry<VideoModel> registry = new ModelRegistry<>();
        for (String dialect : ModelSupport.dialects(ModelKind.VIDEO)) {
            registry.register(dialect, config -> of(dialect, ProviderConfig.from(config)));
        }
        return registry;
    }

    /** 模型名：宿主给了就用，没给就用方言缺省名。 */
    private static String modelName(ProviderConfig config) {
        String name = config.model();
        return name == null || name.isBlank() ? DashScopeVideoModel.DEFAULT_MODEL : name;
    }
}
