package net.hegq.mos4j.model.speech;

/**
 * 语音合成请求。
 *
 * <p><b>字段为什么这么少</b>：只放「每家都有、含义一致」的旋钮（文本、音色、格式、语速）。
 * 各家独有的旋钮（OpenAI 兼容的 {@code instructions}、百炼的 {@code style}）不进契约——
 * 进了就得为每个方言发明一套「方言私有参数」容器，那正是「方言 × kind 全组合开适配器」
 * 想避免的事。
 *
 * @param text   要合成的文本（非空白）
 * @param voice  音色（非空白；各家音色名不同，由方言层映射或直接透传）
 * @param format 音频格式（可空 = 方言缺省；如 {@code mp3} / {@code wav} / {@code pcm}）
 * @param speed  语速（可空 = 方言缺省；大于 0）
 */
public record SpeechRequest(String text, String voice, String format, Double speed) {

    /**
     * @param text   文本（可空 / 空白 = 非法——合成空文本只会得到一段静音）
     * @param voice  音色（可空 / 空白 = 非法）
     * @param format 格式（可空 = 方言缺省；空白按缺省处理）
     * @param speed  语速（可空 = 方言缺省；非正数 = 非法）
     */
    public SpeechRequest {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("llm: 合成文本不能为空");
        }
        if (voice == null || voice.isBlank()) {
            throw new IllegalArgumentException("llm: 合成音色不能为空");
        }
        format = blankToNull(format);
        if (speed != null && speed <= 0) {
            throw new IllegalArgumentException("llm: 语速必须为正数");
        }
    }

    /** 只要文本与音色（格式 / 语速走方言缺省）。 */
    public SpeechRequest(String text, String voice) {
        this(text, voice, null, null);
    }

    /** 文本 + 音色 + 格式（语速走方言缺省）。 */
    public SpeechRequest(String text, String voice, String format) {
        this(text, voice, format, null);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
