package net.hegq.mos4j.model.assembly;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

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
 * <p><b>失败取向</b>：未知协议 fail-closed（{@link #fromId(String)} 报错并列出支持的名字），
 * 不静默挑一个默认协议——挑错了就是拿密钥打错的服务端。
 */
public enum Protocol {

    /** OpenAI Chat Completions 兼容方言（缺省）。 */
    OPENAI("openai", "gpt-4o-mini"),

    /** Anthropic Messages 方言。 */
    ANTHROPIC("anthropic", "claude-sonnet-4-5"),

    /** Gemini GenerateContent 方言。 */
    GEMINI("gemini", "gemini-2.0-flash");

    /** 提供方 id（注册表名字 / 配置文件里的 {@code provider} 值）。 */
    private final String id;

    /** 缺省模型名（宿主没给模型名时用）。 */
    private final String defaultModel;

    Protocol(String id, String defaultModel) {
        this.id = id;
        this.defaultModel = defaultModel;
    }

    /** 提供方 id（注册表名字 / 配置文件里的 {@code provider} 值）。 */
    public String id() {
        return id;
    }

    /** 缺省模型名（宿主没给模型名时用；各协议自己的常用名）。 */
    public String defaultModel() {
        return defaultModel;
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
