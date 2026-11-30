package net.hegq.mos4j.model.protocol.gemini;

import net.hegq.mos4j.model.wire.StreamTermination;

/**
 * Gemini Interactions 协议的流终止规则（机制 M5 的 Interactions 侧）。
 *
 * <p><b>结束标记 = 生命周期事件</b>：Interactions 的流以 {@code interaction.completed}
 * （或 {@code interaction.cancelled} / {@code error}）收尾——它有**显式终止事件**，
 * 不像旧 GenerateContent 那样只能拿 {@code finishReason} 猜。这也是 Interactions 不需要
 * 「要求结束原因」逃生阀的原因：流截断与否，终止事件说了算。
 *
 * <p><b>不在终止事件处提前收手</b>：终止事件之后可能还有尾随事件（最终用量、结束步骤），
 * 读到 EOF 为止；完整性由 {@link #streamIncomplete()} 判定，不靠提前收手。
 */
public final class GeminiInteractionsStreamRules {

    /** 正常结束事件。 */
    public static final String EVENT_COMPLETED = "interaction.completed";

    /** 取消事件。 */
    public static final String EVENT_CANCELLED = "interaction.cancelled";

    /** 错误事件（流以错误收尾）。 */
    public static final String EVENT_ERROR = "error";

    private GeminiInteractionsStreamRules() {
    }

    /**
     * 终止规则（每条流一个实例，非线程安全）。
     *
     * @return 终止规则
     */
    public static StreamTermination<GeminiInteractionsDtos.StreamEvent> termination() {
        return new StreamTermination<>() {
            private boolean seenEnd;

            @Override
            public void observe(GeminiInteractionsDtos.StreamEvent event) {
                if (event == null || event.eventType() == null) {
                    return;
                }
                String type = event.eventType();
                if (EVENT_COMPLETED.equals(type)
                        || EVENT_CANCELLED.equals(type)
                        || EVENT_ERROR.equals(type)) {
                    seenEnd = true;
                }
            }

            @Override
            public boolean isFinal() {
                // 不在终止事件处停读：终止事件之后可能还有尾随事件（用量 / 结束步骤）。
                return false;
            }

            @Override
            public boolean streamIncomplete() {
                return !seenEnd;
            }
        };
    }
}
