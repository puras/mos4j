package net.hegq.mos4j.model.assembly;

import net.hegq.mos4j.model.ModelKind;
import net.hegq.mos4j.model.catalog.ModelRegistry;
import net.hegq.mos4j.model.image.ImageModel;
import net.hegq.mos4j.model.protocol.dashscope.DashScopeConnection;
import net.hegq.mos4j.model.protocol.dashscope.image.DashScopeImageModel;

/**
 * 图像模型的装配工厂：方言 id → 裸模型。
 *
 * <p><b>为什么入口按方言 id（字符串）</b>：与 {@link RerankModels} 同理——
 * {@link Protocol} 是「有 chat 面的方言」清单，图像这类 kind 的方言不一定有 chat 面。
 * 方言 id 的真源落在 {@link ModelSupport}。
 *
 * <p><b>只装配，不做宿主策略</b>：不读环境变量、不要求密钥、不装装饰器、
 * 也不自动开始轮询（轮询是宿主的事——见 {@link net.hegq.mos4j.model.TaskWatcher}）。
 */
public final class ImageModels {

    private ImageModels() {
    }

    /**
     * 按方言 id 装配裸图像模型。
     *
     * @param dialectId 方言 id（目前只有 {@link ModelSupport#DASHSCOPE}）
     * @param config    连接配置（可空 = 全空）
     * @return 裸模型（不带装饰器）
     * @throws IllegalArgumentException 方言未知，或该方言不提供图像（fail-closed，带矩阵）
     */
    public static ImageModel of(String dialectId, ProviderConfig config) {
        ModelSupport.require(dialectId, ModelKind.IMAGE);
        String dialect = dialectId.trim().toLowerCase(java.util.Locale.ROOT);
        return switch (dialect) {
            case ModelSupport.DASHSCOPE -> ofDashScope(config);
            default -> throw new IllegalArgumentException("llm: 方言 " + dialect
                    + " 还没有图像适配器（当前矩阵: " + ModelSupport.matrix() + "）");
        };
    }

    /**
     * 装配百炼原生方言的裸图像模型。
     *
     * @param config 连接配置（可空 = 全空）
     * @return 裸模型
     */
    public static DashScopeImageModel ofDashScope(ProviderConfig config) {
        ProviderConfig effective = config == null ? new ProviderConfig(null, null, null) : config;
        DashScopeConnection connection =
                DashScopeConnection.of(effective.apiKey(), effective.baseUrl());
        return new DashScopeImageModel(connection, modelName(effective));
    }

    /**
     * 标准注册表：每个真有适配器的方言一个名字 → 工厂。
     *
     * @return 注册表
     */
    public static ModelRegistry<ImageModel> standardRegistry() {
        ModelRegistry<ImageModel> registry = new ModelRegistry<>();
        for (String dialect : ModelSupport.dialects(ModelKind.IMAGE)) {
            registry.register(dialect, config -> of(dialect, ProviderConfig.from(config)));
        }
        return registry;
    }

    /** 模型名：宿主给了就用，没给就用方言缺省名。 */
    private static String modelName(ProviderConfig config) {
        String name = config.model();
        return name == null || name.isBlank() ? DashScopeImageModel.DEFAULT_MODEL : name;
    }
}
