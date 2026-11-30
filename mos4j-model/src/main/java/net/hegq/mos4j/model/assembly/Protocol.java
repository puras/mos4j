package net.hegq.mos4j.model.assembly;

import net.hegq.mos4j.model.ModelKind;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 协议（方言）枚举：模型域唯一的协议清单。
 *
 * <p><b>为什么是枚举而不是字符串</b>：协议名字散落在 SDK 门面、CLI、starter 与示例里，
 * 各写一份字符串就迟早漂移（CLI 写 {@code gemini}、starter 拼成 {@code Gemini}、
 * 注册表写成别的）。这里一份枚举：名字、提供方 id、环境变量名、缺省模型名都从它派生。
 *
 * <p><b>环境变量名为什么在这里</b>：变量名是协议的事实（谁家的密钥叫什么），
 * 不是宿主的决定；<b>读不读、要不要密钥</b>才是宿主策略（{@code Mos4j} 门面与
 * starter 那一层）。模型域只提供名字，不去读环境——所以同一个模型既能被宿主
 * 装配（读环境变量兜底），也能被测试直接构造（不碰环境）。
 *
 * <p><b>枚举里只放「有 chat 面」的方言</b>：这个枚举同时是 SDK 门面
 * （{@code Mos4j.Protocol}）的一一对应表——门面的职责是「按协议装一个 chat 模型」，
 * 把只有 rerank 面的方言（{@code cohere}）塞进来，门面就会多出一个
 * 「{@code defaultModel(COHERE)} 该返回什么」的无解分支。只提供非 chat kind 的方言
 * 由 {@link ModelSupport} 的矩阵登记（见那儿的一格 {@code cohere}）。
 *
 * <p><b>失败取向</b>：未知协议 fail-closed（{@link #fromId(String)} 报错并列出支持的名字），
 * 不静默挑一个默认协议——挑错了就是拿密钥打错的服务端。同理，
 * {@link #defaultModel(ModelKind)} 对「本方言不提供的 kind」也 fail-closed 并列出支持项。
 */
public enum Protocol {

    /**
     * OpenAI Chat Completions 兼容方言（缺省）。
     *
     * <p>同一协议的 embedding 端点（{@code /embeddings}）与音频端点
     * （{@code /audio/speech}、{@code /audio/transcriptions}）也在这一格里——
     * DeepSeek / 通义 / GLM / Ollama / vLLM 等兼容网关共用同一套形状。
     */
    OPENAI("openai", Map.of(
            ModelKind.CHAT, "gpt-4o-mini",
            ModelKind.EMBEDDING, "text-embedding-3-small",
            ModelKind.SPEECH, "tts-1",
            ModelKind.ASR, "whisper-1",
            ModelKind.REALTIME, "gpt-realtime")),

    /** Anthropic Messages 方言。 */
    ANTHROPIC("anthropic", Map.of(
            ModelKind.CHAT, "claude-sonnet-4-5")),

    /** Gemini GenerateContent 方言。 */
    GEMINI("gemini", Map.of(
            ModelKind.CHAT, "gemini-2.0-flash"));

    /** 提供方 id（注册表名字 / 配置文件里的 {@code provider} 值）。 */
    private final String id;

    /** 缺省模型名（按 kind 分组：宿主没给模型名时按 kind 取）。 */
    private final Map<ModelKind, String> defaultModels;

    Protocol(String id, Map<ModelKind, String> defaultModels) {
        this.id = id;
        this.defaultModels = defaultModels;
    }

    /** 提供方 id（注册表名字 / 配置文件里的 {@code provider} 值）。 */
    public String id() {
        return id;
    }

    /** 缺省模型名（= {@link #defaultModel(ModelKind)} 的 CHAT；宿主没给模型名时用）。 */
    public String defaultModel() {
        return defaultModel(ModelKind.CHAT);
    }

    /**
     * 某个 kind 的缺省模型名。
     *
     * <p><b>为什么按 kind 分组</b>：一个方言的「常用模型名」不是一个——chat 是
     * {@code gpt-4o-mini}，embedding 是 {@code text-embedding-3-small}。一个字段扛所有
     * kind 的话，装配 embedding 时要么拿错名字，要么在装配入口里再抄一份常量表。
     *
     * @param kind 模型种类
     * @return 该 kind 的缺省模型名
     * @throws IllegalArgumentException kind 为空，或本方言不提供该 kind（fail-closed，列出支持项）
     */
    public String defaultModel(ModelKind kind) {
        if (kind == null) {
            throw new IllegalArgumentException("llm: 取缺省模型名要说明 kind");
        }
        String name = defaultModels.get(kind);
        if (name == null) {
            // 不猜：拿一个别的 kind 的模型名去调端点，只会得到一个 400 或更糟的账单。
            throw new IllegalArgumentException("llm: " + id + " 方言不提供 " + kind
                    + "（支持: " + kinds() + "）");
        }
        return name;
    }

    /** 本方言提供的 kind（按 kind 枚举顺序）。 */
    public Set<ModelKind> kinds() {
        Set<ModelKind> result = new LinkedHashSet<>();
        for (ModelKind kind : ModelKind.values()) {
            if (defaultModels.containsKey(kind)) {
                result.add(kind);
            }
        }
        return java.util.Collections.unmodifiableSet(result);
    }

    /** 本方言是否提供某个 kind。 */
    public boolean supports(ModelKind kind) {
        return kind != null && defaultModels.containsKey(kind);
    }

    /** 密钥的环境变量名。 */
    public String apiKeyEnv() {
        return name() + "_API_KEY";
    }

    /** 基地址的环境变量名。 */
    public String baseUrlEnv() {
        return name() + "_BASE_URL";
    }

    /** 模型名的环境变量名。 */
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