package net.hegq.mos4j.model.assembly;

import net.hegq.mos4j.model.ModelKind;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 协议（方言）枚举：模型域唯一的协议清单。
 *
 * <p><b>为什么是枚举而不是字符串</b>：协议名字散落在 SDK 门面、CLI、starter 与示例里，
 * 各写一份字符串就迟早漂移（CLI 写 {@code gemini}、starter 拼成 {@code Gemini}、注册表写成别的）。
 * 这里一份枚举：名字、提供方 id、环境变量名、以及「这个方言支持哪些 kind」都从它派生。
 *
 * <p><b>环境变量名为什么在这里</b>：变量名是协议的事实（谁家的密钥叫什么），
 * 不是宿主的决定；<b>读不读、要不要密钥</b>才是宿主策略（{@code Mos4j} 门面与
 * starter 那一层）。模型域只提供名字，不去读环境——所以同一个模型既能被宿主
 * 装配（读环境变量兜底），也能被测试直接构造（不碰环境）。
 *
 * <p><b>枚举里不带模型名</b>：各家账号上开通了哪些模型，SDK 无从知道——写死一个名字
 * 等于赌它还在、还开通，赌输的表现是「这么久突然 404」。所以模型名是<b>装配的必填项</b>：
 * 宿主给（参数或环境变量），缺了就在装配期 fail-closed 并点名该给什么。
 * 这里只提供<b>变量名</b>（{@link #modelEnv()}），不提供缺省值。
 *
 * <p><b>枚举里只放「有 chat 面」的方言</b>：这个枚举同时是 SDK 门面
 * （{@code Mos4j.Protocol}）的一一对应表——门面的职责是「按协议装一个 chat 模型」。
 * 只提供非 chat kind 的方言（{@code cohere} / {@code dashscope} / {@code azure-doc}）
 * 由 {@link ModelSupport} 的矩阵登记。
 *
 * <p><b>失败取向</b>：未知协议 fail-closed（{@link #fromId(String)} 报错并列出支持的名字），
 * 不静默挑一个默认协议——挑错了就是拿密钥打错的服务端。
 */
public enum Protocol {

    /**
     * OpenAI Chat Completions 兼容方言（缺省）。
     *
     * <p>同一协议的 embedding 端点（{@code /embeddings}）与音频端点
     * （{@code /audio/speech}、{@code /audio/transcriptions}）与实时通道也在这一格里——
     * DeepSeek / 通义 / GLM / Ollama / vLLM 等兼容网关共用同一套形状。
     */
    OPENAI("openai", Set.of(ModelKind.CHAT, ModelKind.EMBEDDING, ModelKind.SPEECH,
            ModelKind.ASR, ModelKind.REALTIME)),

    /** Anthropic Messages 方言。 */
    ANTHROPIC("anthropic", Set.of(ModelKind.CHAT)),

    /**
     * Gemini Interactions 方言（Google 当前的对话主线）。
     *
     * <p>端点 {@code POST {base}/interactions}，响应是类型化 {@code steps[]}，
     * 流以 {@code interaction.completed} 事件收尾。
     */
    GEMINI("gemini", Set.of(ModelKind.CHAT)),

    /**
     * Gemini GenerateContent 方言（**旧协议**）。
     *
     * <p>端点 {@code POST {base}/models/{model}:generateContent}，响应是 {@code candidates[]}，
     * 结束靠 {@code finishReason}。主线换成 Interactions 后它仍然保留：
     * 存量网关与宿主还在用这条线格式，所以单独给一个协议 id，不与主线混用。
     */
    GEMINI_GENERATE_CONTENT("gemini-generatecontent", Set.of(ModelKind.CHAT));

    /** 提供方 id（注册表名字 / 配置文件里的 {@code provider} 值）。 */
    private final String id;

    /** 本方言支持的 kind（同一份字段派生 {@link #supports(ModelKind)} 与支持矩阵）。 */
    private final Set<ModelKind> kinds;

    Protocol(String id, Set<ModelKind> kinds) {
        this.id = id;
        this.kinds = Set.copyOf(kinds);
    }

    /** 提供方 id（注册表名字 / 配置文件里的 {@code provider} 值）。 */
    public String id() {
        return id;
    }

    /**
     * 本方言支持的 kind（按 kind 枚举顺序）。
     *
     * @return 支持的 kind
     */
    public Set<ModelKind> kinds() {
        java.util.Set<ModelKind> ordered = new java.util.LinkedHashSet<>();
        for (ModelKind kind : ModelKind.values()) {
            if (kinds.contains(kind)) {
                ordered.add(kind);
            }
        }
        return java.util.Collections.unmodifiableSet(ordered);
    }

    /**
     * 本方言是否支持某个 kind。
     *
     * @param kind 模型种类
     * @return 支持则 {@code true}
     */
    public boolean supports(ModelKind kind) {
        return kind != null && kinds.contains(kind);
    }

    /** 密钥的环境变量名。 */
    public String apiKeyEnv() {
        return name() + "_API_KEY";
    }

    /** 基地址的环境变量名。 */
    public String baseUrlEnv() {
        return name() + "_BASE_URL";
    }

    /** 模型名的环境变量名（只有名字，没有缺省值——各家可用模型不同，框架不猜）。 */
    public String modelEnv() {
        return name() + "_MODEL";
    }

    /**
     * 按提供方 id 找协议（大小写不敏感；{@code null} 与空白 = 未给）。
     *
     * @param id 提供方 id（如 {@code openai}）
     * @return 协议
     * @throws IllegalArgumentException 未知协议（fail-closed，错误里列出支持的名字）
     */
    public static Protocol fromId(String id) {
        String key = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
        for (Protocol protocol : values()) {
            if (protocol.id.equals(key)) {
                return protocol;
            }
        }
        throw new IllegalArgumentException(
                "llm: 未知协议 \"" + id + "\"（支持: " + String.join(" / ", ids()) + "）");
    }

    /** 全部提供方 id（按枚举顺序）。 */
    public static List<String> ids() {
        return Arrays.stream(values()).map(Protocol::id).toList();
    }
}
