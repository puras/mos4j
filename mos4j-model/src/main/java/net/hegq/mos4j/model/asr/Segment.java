package net.hegq.mos4j.model.asr;

/**
 * 转写里的一段（带时间戳）。
 *
 * <p><b>时间是秒（浮点）</b>：服务端给的就是秒；换成毫秒会让调用方再乘一次，
 * 乘错就是 1000 倍偏差（而且不报错）。
 *
 * @param startSeconds 起点（秒，非负）
 * @param endSeconds   终点（秒，不早于起点）
 * @param text         这一段的文本
 */
public record Segment(double startSeconds, double endSeconds, String text) {

    /**
     * @param startSeconds 起点（负数 = 非法）
     * @param endSeconds   终点（早于起点 = 非法）
     * @param text         文本（可空 = 非法）
     */
    public Segment {
        if (startSeconds < 0) {
            throw new IllegalArgumentException("llm: 分段起点不能为负");
        }
        if (endSeconds < startSeconds) {
            throw new IllegalArgumentException("llm: 分段终点早于起点");
        }
        text = java.util.Objects.requireNonNull(text, "llm: 分段没有文本");
    }
}
