package net.hegq.mos4j.model.realtime;

/**
 * 实时会话里的音频格式。
 *
 * <p><b>为什么显式带采样率</b>：实时会话最常见的坑是「发出去的音频和收到的音频不是一回事」——
 * 24kHz 的 PCM 被当成 16kHz 播放，对方听到的是「快进版的怪声」。
 * 帧里只有字节，没有采样率，于是采样率必须由会话配置显式声明。
 *
 * @param sampleRate     采样率（Hz，正数）
 * @param channels       声道数（正数）
 * @param bitsPerSample  每采样位宽（正数）
 */
public record AudioFormat(int sampleRate, int channels, int bitsPerSample) {

    /**
     * @param sampleRate    采样率（正数）
     * @param channels      声道数（正数）
     * @param bitsPerSample 每采样位宽（正数）
     */
    public AudioFormat {
        if (sampleRate <= 0) {
            throw new IllegalArgumentException("llm: 采样率必须为正数");
        }
        if (channels <= 0) {
            throw new IllegalArgumentException("llm: 声道数必须为正数");
        }
        if (bitsPerSample <= 0) {
            throw new IllegalArgumentException("llm: 每采样位宽必须为正数");
        }
    }

    /** 16bit PCM 单声道（最常见的语音会话格式）。 */
    public static AudioFormat pcm16Mono(int sampleRate) {
        return new AudioFormat(sampleRate, 1, 16);
    }
}
