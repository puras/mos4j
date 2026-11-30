package net.hegq.mos4j.model.assembly;

import net.hegq.mos4j.model.ModelKind;

/**
 * 模型名的装配口径：<b>必填，框架不猜</b>。
 *
 * <p><b>为什么不给缺省名</b>：各家账号上开通了哪些模型，SDK 无从知道。写死一个名字
 * 等于赌它「还在、还开通、名字没改」——赌输的表现是「跑了半年突然 404」，
 * 而且错在运行期、离改动很远。所以缺口径是：宿主给（参数或环境变量），
 * 缺失就在<b>装配期</b>报错并点名该给什么。
 *
 * <p><b>为什么收在一个地方</b>：八个装配入口（chat / 嵌入 / 语音 / 转写 / 图像 / 视频 /
 * 文件 / 实时）都要同一句话。各写一份的结果是报错文案漂移，或者某一族忘了检查、
 * 把空模型名发到服务端（服务端回 404 还是 400，看运气）。
 */
final class ModelNames {

    private ModelNames() {
    }

    /**
     * 取模型名，缺失则 fail-closed。
     *
     * @param config    连接配置（可空 = 没给）
     * @param dialectId 方言 id（如 {@code openai} / {@code dashscope}）
     * @param kind      模型种类
     * @return 模型名（已去首尾空白）
     * @throws IllegalArgumentException 没给模型名（错误里点名参数与环境变量）
     */
    static String require(ProviderConfig config, String dialectId, ModelKind kind) {
        String name = config == null ? null : config.model();
        if (name != null && !name.isBlank()) {
            return name.trim();
        }
        throw new IllegalArgumentException("llm: 装配 " + dialectId + " 的 " + kind
                + " 模型要给出模型名（ProviderConfig.model" + envHint(dialectId) + "）——"
                + "各家账号上可用模型不同，框架不替你猜");
    }

    /** 环境变量提示：只有登记在 {@link Protocol} 里的方言才有约定的变量名。 */
    private static String envHint(String dialectId) {
        for (Protocol protocol : Protocol.values()) {
            if (protocol.id().equals(dialectId)) {
                return "，或环境变量 " + protocol.modelEnv();
            }
        }
        return "";
    }
}
