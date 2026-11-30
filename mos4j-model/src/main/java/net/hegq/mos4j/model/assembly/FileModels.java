package net.hegq.mos4j.model.assembly;

import net.hegq.mos4j.model.ModelKind;
import net.hegq.mos4j.model.catalog.ModelRegistry;
import net.hegq.mos4j.model.file.FileModel;
import net.hegq.mos4j.model.protocol.azure.document.AzureDocumentConnection;
import net.hegq.mos4j.model.protocol.azure.document.AzureDocumentModel;

/**
 * 文件解析模型的装配工厂：方言 id → 裸模型。
 *
 * <p><b>只装配，不做宿主策略</b>：不读环境变量、不要求密钥、不自动轮询。
 */
public final class FileModels {

    private FileModels() {
    }

    /**
     * 按方言 id 装配裸文件解析模型。
     *
     * @param dialectId 方言 id（目前只有 {@link ModelSupport#AZURE_DOC}）
     * @param config    连接配置（可空 = 全空）
     * @return 裸模型
     * @throws IllegalArgumentException 方言未知，或该方言不提供文件解析（fail-closed，带矩阵）
     */
    public static FileModel of(String dialectId, ProviderConfig config) {
        ModelSupport.require(dialectId, ModelKind.FILE);
        String dialect = dialectId.trim().toLowerCase(java.util.Locale.ROOT);
        return switch (dialect) {
            case ModelSupport.AZURE_DOC -> ofAzureDoc(config);
            default -> throw new IllegalArgumentException("llm: 方言 " + dialect
                    + " 还没有文件解析适配器（当前矩阵: " + ModelSupport.matrix() + "）");
        };
    }

    /**
     * 装配 Azure 文档智能方言的裸文件解析模型。
     *
     * @param config 连接配置（可空 = 全空；{@code apiKey} = 订阅密钥，{@code baseUrl} = 端点）
     * @return 裸模型
     */
    public static AzureDocumentModel ofAzureDoc(ProviderConfig config) {
        ProviderConfig effective = config == null ? new ProviderConfig(null, null, null) : config;
        AzureDocumentConnection connection = new AzureDocumentConnection(
                effective.apiKey(), effective.baseUrl(),
                AzureDocumentConnection.DEFAULT_API_VERSION,
                modelId(effective));
        return new AzureDocumentModel(connection);
    }

    /**
     * 标准注册表：每个真有适配器的方言一个名字 → 工厂。
     *
     * @return 注册表
     */
    public static ModelRegistry<FileModel> standardRegistry() {
        ModelRegistry<FileModel> registry = new ModelRegistry<>();
        for (String dialect : ModelSupport.dialects(ModelKind.FILE)) {
            registry.register(dialect, config -> of(dialect, ProviderConfig.from(config)));
        }
        return registry;
    }

    /** 模型 id：宿主给了就用宿主给的。 */
    private static String modelId(ProviderConfig config) {
        String name = config.model();
        return name == null || name.isBlank() ? AzureDocumentConnection.DEFAULT_MODEL : name;
    }
}
