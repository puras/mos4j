package net.hegq.mos4j.model.realtime;

/**
 * 实时会话里的事件（方言无关）。
 *
 * <p><b>为什么只有这几种</b>：实时协议的线格式各家不同（OpenAI 是 {@code response.audio.delta}
 * 加 base64，百炼是别的形状），但<b>会话来来去去就这几件事</b>：
 * 用户说话（音频 / 文本）、模型说话（音频 / 文本）、出错、会话结束。
 * 契约只描述这几件事；方言私有的旋钮走「宿主自己拼原始事件」的逃生舱
 * （见 {@link net.hegq.mos4j.model.realtime.RealtimeEvent.Raw}）。
 *
 * <p><b>音频用增量</b>：实时场景里音频天然是流（一块一块来），
 * 契约不提供「一整段音频」——那会逼着宿主先把流缓存下来，实时就变成了非实时。
 */
public sealed interface RealtimeEvent {

    /** 用户文本（一句话 / 一次输入）。 */
    record TextInput(String text) implements RealtimeEvent {
        /**
         * @param text 文本（非空白）
         */
        public TextInput {
            if (text == null || text.isBlank()) {
                throw new IllegalArgumentException("llm: 实时文本输入不能为空");
            }
        }
    }

    /** 用户音频增量（原始 PCM 字节，格式见会话配置）。 */
    record AudioInput(byte[] pcm) implements RealtimeEvent {
        /**
         * @param pcm 音频字节（非空）
         */
        public AudioInput {
            if (pcm == null) {
                throw new IllegalArgumentException("llm: 实时音频增量没有内容");
            }
            pcm = pcm.clone();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof AudioInput that && java.util.Arrays.equals(pcm, that.pcm);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.hashCode(pcm);
        }

        /** 字节不进日志。 */
        @Override
        public String toString() {
            return "RealtimeEvent.AudioInput[size=" + pcm.length + "]";
        }
    }

    /**
     * 模型文本 / 转写。
     *
     * @param text     文本（可空 = 本次没有文本内容）
     * @param complete 是否已说完这一段（{@code false} = 还在增量中）
     */
    record TextOutput(String text, boolean complete) implements RealtimeEvent {
    }

    /** 模型音频增量（原始 PCM 字节，格式见会话配置）。 */
    record AudioOutput(byte[] pcm) implements RealtimeEvent {
        /**
         * @param pcm 音频字节（非空）
         */
        public AudioOutput {
            if (pcm == null) {
                throw new IllegalArgumentException("llm: 实时音频增量没有内容");
            }
            pcm = pcm.clone();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof AudioOutput that && java.util.Arrays.equals(pcm, that.pcm);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.hashCode(pcm);
        }

        /** 字节不进日志。 */
        @Override
        public String toString() {
            return "RealtimeEvent.AudioOutput[size=" + pcm.length + "]";
        }
    }

    /** 服务端报错。 */
    record Failure(String code, String message) implements RealtimeEvent {
        /**
         * @param code    错误码（可空）
         * @param message 错误说明（可空）
         */
        public Failure {
            code = code == null || code.isBlank() ? null : code;
            message = message == null || message.isBlank() ? null : message;
        }
    }

    /** 会话结束（服务端关的，或传输断了）。 */
    record Closed(String reason) implements RealtimeEvent {
        /**
         * @param reason 结束原因（可空）
         */
        public Closed {
            reason = reason == null || reason.isBlank() ? null : reason;
        }
    }

    /**
     * 逃生舱：方言私有的原始事件（宿主自己拼好的 JSON）。
     *
     * <p><b>为什么留它</b>：实时协议的旋钮长得太快（OpenAI 一个月能加三个事件），
     * 契约追不上全部。与其让宿主绕开框架自己去开 socket，
     * 不如给一条「原样发出去」的路子——<b>方言适配器不解析它</b>，只负责送。
     *
     * <p><b>也用于收</b>：方言适配器不认识的服务端事件会原样交给宿主
     * （不丢，也不猜它是什么意思）。
     */
    record Raw(String json) implements RealtimeEvent {
        /**
         * @param json 原始 JSON（非空白）
         */
        public Raw {
            if (json == null || json.isBlank()) {
                throw new IllegalArgumentException("llm: 原始事件不能为空");
            }
        }
    }
}
