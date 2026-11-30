package net.hegq.mos4j.model.protocol.openai;

import java.util.Locale;
import java.util.Map;

/**
 * OpenAI 兼容方言的音频类型对照表（格式 ↔ 媒体类型 ↔ 扩展名）。
 *
 * <p><b>为什么要有这张表</b>：TTS 的「格式」是字符串（{@code mp3} / {@code wav} /…），
 * ASR 上传要的是媒体类型与文件名扩展名。三处各写一份映射就会漂移——
 * 而漂移的表现是「服务端说音频格式不对」，极难定位。
 *
 * <p><b>不认识的格式一律拒绝</b>：宁可装配期 / 调用期报错，也不要发一个自己都叫不出名字的
 * 格式过去，再把服务端的 400 当成「模型不可用」。
 */
public final class AudioTypes {

    /** 缺省音频格式（OpenAI 兼容方言的默认输出是 mp3）。 */
    public static final String DEFAULT_FORMAT = "mp3";

    /** 格式 → 媒体类型。 */
    private static final Map<String, String> FORMAT_TO_MEDIA_TYPE = Map.of(
            "mp3", "audio/mpeg",
            "opus", "audio/opus",
            "aac", "audio/aac",
            "flac", "audio/flac",
            "wav", "audio/wav",
            "pcm", "audio/pcm");

    /** 媒体类型 → 扩展名（上传时的文件名；服务端常按扩展名判格式）。 */
    private static final Map<String, String> MEDIA_TYPE_TO_EXTENSION = Map.ofEntries(
            Map.entry("audio/mpeg", "mp3"),
            Map.entry("audio/mp3", "mp3"),
            Map.entry("audio/opus", "opus"),
            Map.entry("audio/aac", "aac"),
            Map.entry("audio/flac", "flac"),
            Map.entry("audio/wav", "wav"),
            Map.entry("audio/x-wav", "wav"),
            Map.entry("audio/wave", "wav"),
            Map.entry("audio/pcm", "pcm"),
            Map.entry("audio/l16", "pcm"),
            Map.entry("audio/ogg", "ogg"),
            Map.entry("audio/webm", "webm"),
            Map.entry("audio/mp4", "m4a"),
            Map.entry("audio/x-m4a", "m4a"));

    private AudioTypes() {
    }

    /**
     * 格式 → 媒体类型。
     *
     * @param format 音频格式（可空 = 缺省 mp3）
     * @return 媒体类型
     * @throws IllegalArgumentException 不认识的格式（fail-closed）
     */
    public static String mediaTypeOf(String format) {
        String key = format == null || format.isBlank()
                ? DEFAULT_FORMAT : format.trim().toLowerCase(Locale.ROOT);
        String mediaType = FORMAT_TO_MEDIA_TYPE.get(key);
        if (mediaType == null) {
            throw new IllegalArgumentException("llm: 不认识的音频格式 \"" + format
                    + "\"（支持: " + String.join(" / ", FORMAT_TO_MEDIA_TYPE.keySet()) + "）");
        }
        return mediaType;
    }

    /**
     * 媒体类型 → 扩展名（不含点）。
     *
     * @param mediaType 媒体类型（可空 = 未知）
     * @return 扩展名（不认识时给 {@code bin}）
     */
    public static String extensionOf(String mediaType) {
        if (mediaType == null || mediaType.isBlank()) {
            return "bin";
        }
        String key = mediaType.trim().toLowerCase(Locale.ROOT);
        int parameters = key.indexOf(';');
        if (parameters > 0) {
            key = key.substring(0, parameters).trim();
        }
        return MEDIA_TYPE_TO_EXTENSION.getOrDefault(key, "bin");
    }
}
