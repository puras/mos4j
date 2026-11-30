package net.hegq.mos4j.model.realtime;

/**
 * 传输层收到的一帧（WebSocket 的两种帧：文本 / 二进制）。
 *
 * <p><b>为什么帧不是事件</b>：帧是「字节怎么来」的传输事实，事件是「这意味着什么」的语义事实。
 * 把两者混在一起，传输层就得认识协议语义——那会让「换一个 WebSocket 实现」变成重写协议适配器。
 */
public sealed interface RealtimeFrame {

    /** 文本帧。 */
    record Text(String payload) implements RealtimeFrame {
        /**
         * @param payload 文本内容（非空）
         */
        public Text {
            if (payload == null) {
                throw new IllegalArgumentException("llm: 文本帧没有内容");
            }
        }
    }

    /** 二进制帧。 */
    record Binary(byte[] payload) implements RealtimeFrame {
        /**
         * @param payload 字节（非空）
         */
        public Binary {
            if (payload == null) {
                throw new IllegalArgumentException("llm: 二进制帧没有内容");
            }
            payload = payload.clone();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Binary that && java.util.Arrays.equals(payload, that.payload);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.hashCode(payload);
        }

        /** 字节不进日志。 */
        @Override
        public String toString() {
            return "RealtimeFrame.Binary[size=" + payload.length + "]";
        }
    }
}
