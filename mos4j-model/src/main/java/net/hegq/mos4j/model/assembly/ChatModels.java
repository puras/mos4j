package net.hegq.mos4j.model.assembly;

import net.hegq.mos4j.model.catalog.ModelRegistry;
import net.hegq.mos4j.model.chat.ChatModel;
import net.hegq.mos4j.model.protocol.anthropic.chat.AnthropicChatModel;
import net.hegq.mos4j.model.protocol.anthropic.chat.AnthropicConfig;
import net.hegq.mos4j.model.protocol.gemini.chat.GeminiChatModel;
import net.hegq.mos4j.model.protocol.gemini.chat.GeminiConfig;
import net.hegq.mos4j.model.protocol.openai.chat.OpenAiChatModel;
import net.hegq.mos4j.model.protocol.openai.chat.OpenAiConfig;

/**
 * 标准模型的装配工厂：协议 → 裸模型。
 *
 * <p><b>只装配，不做宿主策略</b>：不读环境变量、不要求密钥、不装装饰器。
 * 这里补的缺省只有「协议自己的」那些（基址、模型名）；密钥要不要、环境变量怎么兜底，
 * 是宿主的决定（{@code Mos4j.defaultModel} 那一层）。
 *
 * <p><b>产出的是裸模型</b>：重试 / 超时 / 降级 / 观测由调用方用装饰器显式叠加
 * （见 {@code net.hegq.mos4j.model.decorate}）——工厂替宿主打开横切能力，
 * 就会出现「一次输入多次调用」而审计里看不出来。
 *
 * <p><b>为什么 Gemini 的逃生阀是单独一个入口</b>：{@code requireFinish} 只对 Gemini 有意义。
 * 做成 {@link #ofGemini(ProviderConfig, boolean)} 而不是「所有协议都收这个参数再判断」，
 * 是让「给非 Gemini 设一个不生效的开关」这件事在类型上就做不到——
 * 少一个开关就少一个会被静默忽略的旋钮。
 *
 * <p><b>两个入口形状</b>：协议在编译期就定死（写死一家）时用
 * {@link #ofOpenAI(ProviderConfig)} / {@link #ofAnthropic(ProviderConfig)} /
 * {@link #ofGemini(ProviderConfig)}——名字直白，且返回<b>具体类型</b>
 * （协议专属的能力可直接调，不用强转）；协议来自配置 / 注册表时用泛型
 * {@link #of(Protocol, ProviderConfig)}。
 */
public final class ChatModels {

    private ChatModels() {
    }

    /**
     * 按协议装配裸模型。
     *
     * @param protocol 协议
     * @param config   连接配置（可空 = 全空：基址与模型名走协议缺省，密钥不带）
     * @return 裸模型（不带装饰器）
     * @throws IllegalArgumentException 协议为 {@code null}
     */
    public static ChatModel of(Protocol protocol, ProviderConfig config) {
        if (protocol == null) {
            throw new IllegalArgumentException("llm: 协议不能为空");
        }
        return switch (protocol) {
            case OPENAI -> ofOpenAI(config);
            case ANTHROPIC -> ofAnthropic(config);
            case GEMINI -> ofGemini(config);
        };
    }

    /**
     * 装配 OpenAI 方言的裸模型。
     *
     * @param config 连接配置（可空 = 全空）
     * @return OpenAI 裸模型
     */
    public static OpenAiChatModel ofOpenAI(ProviderConfig config) {
        ProviderConfig effective = effective(config);
        return new OpenAiChatModel(OpenAiConfig.of(effective.apiKey(), effective.baseUrl(),
                modelName(effective, Protocol.OPENAI)));
    }

    /**
     * 装配 Anthropic 方言的裸模型。
     *
     * @param config 连接配置（可空 = 全空）
     * @return Anthropic 裸模型
     */
    public static AnthropicChatModel ofAnthropic(ProviderConfig config) {
        ProviderConfig effective = effective(config);
        return new AnthropicChatModel(AnthropicConfig.of(effective.apiKey(), effective.baseUrl(),
                modelName(effective, Protocol.ANTHROPIC)));
    }

    /**
     * 装配 Gemini 方言的裸模型（缺省**要求**结束原因）。
     *
     * @param config 连接配置（可空 = 全空）
     * @return Gemini 裸模型
     */
    public static GeminiChatModel ofGemini(ProviderConfig config) {
        return ofGemini(config, true);
    }

    /**
     * 装配 Gemini 模型（带「结束原因」逃生阀）。
     *
     * <p>{@code requireFinish=false} = 流读完即算完整：给不报 {@code finishReason} 的网关用
     * （缺省要求时，缺 {@code finishReason} 的正常回答会被当成截断——假失败）。
     *
     * <p><b>为什么只有 Gemini 有这个参数</b>：结束原因是 Gemini 线格式独有的概念，
     * 其他协议没有对应字段。做成「所有协议都收这个参数再判断」就等于凭空多一个
     * 能被静默忽略的旋钮——所以它只出现在 Gemini 的入口上。
     *
     * @param config        连接配置（可空 = 全空）
     * @param requireFinish 是否要求结束原因
     * @return Gemini 裸模型
     */
    public static GeminiChatModel ofGemini(ProviderConfig config, boolean requireFinish) {
        ProviderConfig effective = effective(config);
        return new GeminiChatModel(GeminiConfig.of(effective.apiKey(), effective.baseUrl(),
                modelName(effective, Protocol.GEMINI)), requireFinish);
    }

    /**
     * 标准注册表：{@code openai} / {@code anthropic} / {@code gemini} 三个名字 → 工厂。
     *
     * <p><b>注册表只做映射</b>：它产出的是裸模型，不认识协议差异，也不装横切能力。
     * 未注册的名字 fail-closed 并列出已注册的名字（见 {@link ModelRegistry}）。
     *
     * @return 注册了三个标准协议的注册表
     */
    public static ModelRegistry<ChatModel> standardRegistry() {
        ModelRegistry<ChatModel> registry = new ModelRegistry<>();
        for (Protocol protocol : Protocol.values()) {
            registry.register(protocol.id(),
                    config -> of(protocol, ProviderConfig.from(config)));
        }
        return registry;
    }

    /** 配置为空 = 全空（不是 null 引用）。 */
    private static ProviderConfig effective(ProviderConfig config) {
        return config == null ? new ProviderConfig(null, null, null) : config;
    }

    /** 模型名：宿主给了就用，没给（或只给空白）就用协议的缺省模型名。 */
    private static String modelName(ProviderConfig config, Protocol protocol) {
        String name = config.model();
        return name == null || name.isBlank() ? protocol.defaultModel() : name;
    }
}
