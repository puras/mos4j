package net.hegq.mos4j.model.assembly;

import net.hegq.mos4j.model.ModelKind;
import net.hegq.mos4j.model.asr.TranscribeModel;
import net.hegq.mos4j.model.catalog.ModelRegistry;
import net.hegq.mos4j.model.protocol.openai.OpenAiConnection;
import net.hegq.mos4j.model.protocol.openai.asr.OpenAiTranscribeModel;

/**
 * 语音识别模型的装配工厂（与 {@link ChatModels} / {@link EmbeddingModels} 平级，互不依赖）。
 *
 * <p><b>只装配，不做宿主策略</b>：不读环境变量、不要求密钥、不装装饰器。
 *
 * <p><b>未支持的组合在装配期失败</b>：只有 OpenAI 兼容方言有 ASR 适配器
 * （{@code POST /audio/transcriptions}），其它方言 fail-closed 并列出
 * {@link ModelSupport#matrix() 支持矩阵}。
 */
public final class TranscribeModels {

    private TranscribeModels() {
    }

    /**
     * 按协议装配裸 ASR 模型。
     *
     * @param protocol 协议
     * @param config   连接配置（可空 = 全空：基址与模型名走协议缺省，密钥不带）
     * @return 裸模型（不带装饰器）
     * @throws IllegalArgumentException 协议为空，或该协议不支持 ASR（fail-closed，带矩阵）
     */
    public static TranscribeModel of(Protocol protocol, ProviderConfig config) {
        if (protocol == null) {
            throw new IllegalArgumentException("llm: 协议不能为空");
        }
        ModelSupport.require(protocol.id(), ModelKind.ASR);
        return switch (protocol) {
            case OPENAI -> ofOpenAI(config);
            case ANTHROPIC, GEMINI -> throw new IllegalArgumentException(
                    "llm: " + protocol.id() + " 方言还没有 ASR 适配器（当前矩阵: "
                            + ModelSupport.matrix() + "）");
        };
    }

    /**
     * 装配 OpenAI 兼容方言的裸 ASR 模型。
     *
     * @param config 连接配置（可空 = 全空）
     * @return 裸模型
     */
    public static OpenAiTranscribeModel ofOpenAI(ProviderConfig config) {
        ProviderConfig effective = config == null ? new ProviderConfig(null, null, null) : config;
        OpenAiConnection connection = OpenAiConnection.of(effective.apiKey(), effective.baseUrl());
        return new OpenAiTranscribeModel(connection, modelName(effective, Protocol.OPENAI));
    }

    /**
     * 标准注册表：{@code openai} 一个名字 → 工厂。
     *
     * @return 注册表
     */
    public static ModelRegistry<TranscribeModel> standardRegistry() {
        ModelRegistry<TranscribeModel> registry = new ModelRegistry<>();
        for (Protocol protocol : Protocol.values()) {
            if (!ModelSupport.supports(protocol.id(), ModelKind.ASR)) {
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
                ? protocol.defaultModel(ModelKind.ASR) : name;
    }
}
