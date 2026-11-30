package net.hegq.mos4j.examples.realtime;

import net.hegq.mos4j.model.assembly.ProviderConfig;

/**
 * 实时示例的配置（改这里就能换端点 / 模型）。
 *
 * <p><b>框架不读环境变量</b>——这里的读取发生在示例层（宿主的位置），不在模型层。
 */
public final class RealtimeConfig {

    private RealtimeConfig() {
    }

    /** 连接配置（OpenAI Realtime 方言）。 */
    public static ProviderConfig realtime() {
        return new ProviderConfig(env("OPENAI_API_KEY"),
                env("OPENAI_REALTIME_BASE_URL"), env("OPENAI_REALTIME_MODEL"));
    }

    private static String env(String name) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? null : value;
    }
}
