package net.hegq.mos4j.examples.media;

import net.hegq.mos4j.model.assembly.ProviderConfig;

import java.nio.file.Path;

/**
 * 图像与视频示例的配置（改这里就能换方言 / 模型 / 端点）。
 *
 * <p><b>框架不读环境变量</b>——这里的读取发生在示例层（宿主的位置），不在模型层。
 */
public final class MediaConfig {

    /** 图像提示词。 */
    public static final String IMAGE_PROMPT = "一只坐在窗台上的橘猫";

    /** 图像尺寸。 */
    public static final String IMAGE_SIZE = "1024x1024";

    /** 视频提示词。 */
    public static final String VIDEO_PROMPT = "海浪拍打礁石";

    /** 视频时长（秒）。 */
    public static final int VIDEO_SECONDS = 5;

    private MediaConfig() {
    }

    /** 图像的连接配置（百炼原生方言）。 */
    public static ProviderConfig image() {
        return new ProviderConfig(env("DASHSCOPE_API_KEY"),
                env("DASHSCOPE_BASE_URL"), env("DASHSCOPE_IMAGE_MODEL"));
    }

    /** 视频的连接配置（百炼原生方言）。 */
    public static ProviderConfig video() {
        return new ProviderConfig(env("DASHSCOPE_API_KEY"),
                env("DASHSCOPE_BASE_URL"), env("DASHSCOPE_VIDEO_MODEL"));
    }

    /** 产物目录（宿主自己的地盘）。 */
    public static Path outputDir() {
        return Path.of("target", "media");
    }

    private static String env(String name) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? null : value;
    }
}
