package net.hegq.mos4j.model.realtime;

/**
 * 实时会话的配置。
 *
 * <p><b>只放每家都有的旋钮</b>：模型名、音色、系统提示、输入输出音频格式。
 * 方言私有的（VAD 阈值、工具、打断策略…）不进契约——
 * 需要时用 {@link RealtimeEvent.Raw} 自己发。
 *
 * @param model        模型名（可空 = 方言缺省）
 * @param voice        音色（可空 = 方言缺省）
 * @param instructions 系统提示（可空 = 无）
 * @param inputFormat  输入音频格式（可空 = 方言缺省）
 * @param outputFormat 输出音频格式（可空 = 方言缺省）
 */
public record RealtimeOptions(String model, String voice, String instructions,
                              AudioFormat inputFormat, AudioFormat outputFormat) {

    /**
     * @param model        模型名（可空 = 方言缺省）
     * @param voice        音色（可空 = 方言缺省）
     * @param instructions 系统提示（可空 = 无）
     * @param inputFormat  输入音频格式（可空 = 方言缺省）
     * @param outputFormat 输出音频格式（可空 = 方言缺省）
     */
    public RealtimeOptions {
        model = blankToNull(model);
        voice = blankToNull(voice);
        instructions = blankToNull(instructions);
    }

    /** 什么都不改（用方言缺省）。 */
    public static RealtimeOptions defaults() {
        return new RealtimeOptions(null, null, null, null, null);
    }

    /** 换模型名。 */
    public RealtimeOptions withModel(String newModel) {
        return new RealtimeOptions(newModel, voice, instructions, inputFormat, outputFormat);
    }

    /** 换音色。 */
    public RealtimeOptions withVoice(String newVoice) {
        return new RealtimeOptions(model, newVoice, instructions, inputFormat, outputFormat);
    }

    /** 换系统提示。 */
    public RealtimeOptions withInstructions(String newInstructions) {
        return new RealtimeOptions(model, voice, newInstructions, inputFormat, outputFormat);
    }

    /** 换输入音频格式。 */
    public RealtimeOptions withInputFormat(AudioFormat newFormat) {
        return new RealtimeOptions(model, voice, instructions, newFormat, outputFormat);
    }

    /** 换输出音频格式。 */
    public RealtimeOptions withOutputFormat(AudioFormat newFormat) {
        return new RealtimeOptions(model, voice, instructions, inputFormat, newFormat);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
