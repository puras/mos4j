package net.hegq.mos4j.examples.speech;

import net.hegq.mos4j.model.assembly.ProviderConfig;

import java.nio.file.Path;

/**
 * 语音与文档示例的配置（改这里就能换方言 / 模型 / 端点）。
 *
 * <p><b>框架不读环境变量</b>——这里的读取发生在示例层（宿主的位置），不在模型层。
 */
public final class SpeechConfig {

    /** 合成文本。 */
    public static final String TEXT = "你好，MoS4J。";

    /** 音色。 */
    public static final String VOICE = "alloy";

    /** 音频格式。 */
    public static final String FORMAT = "mp3";

    private SpeechConfig() {
    }

    /** TTS 的连接配置（OpenAI 兼容方言）。 */
    public static ProviderConfig speech() {
        return new ProviderConfig(env("OPENAI_API_KEY"),
                env("OPENAI_BASE_URL"), env("OPENAI_TTS_MODEL"));
    }

    /** ASR 的连接配置（OpenAI 兼容方言）。 */
    public static ProviderConfig transcribe() {
        return new ProviderConfig(env("OPENAI_API_KEY"),
                env("OPENAI_BASE_URL"), env("OPENAI_ASR_MODEL"));
    }

    /** 文件解析的连接配置（Azure 文档智能方言：密钥 = 订阅密钥，端点 = 服务端点）。 */
    public static ProviderConfig document() {
        return new ProviderConfig(env("AZURE_DOCUMENT_KEY"),
                env("AZURE_DOCUMENT_ENDPOINT"), env("AZURE_DOCUMENT_MODEL"));
    }

    /** 产物目录（宿主自己的地盘）。 */
    public static Path outputDir() {
        return Path.of("target", "speech");
    }

    private static String env(String name) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? null : value;
    }
}
