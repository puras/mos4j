package net.hegq.mos4j.model.protocol.gemini;

import net.hegq.mos4j.model.wire.StreamTermination;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Gemini Interactions 流终止规则（wire 层，机制 M5 的 Interactions 侧）的单测。
 *
 * <p><b>口径</b>：Interactions 有**显式终止事件**（{@code interaction.completed} /
 * {@code interaction.cancelled} / {@code error}）——收到即完整；一个都没收到 = 截断。
 * 不像旧方言那样靠 {@code finishReason} 猜，也不需要「要求结束原因」逃生阀。
 *
 * <p>DTO 是协议内私有，所以测试住在本包内。
 */
class GeminiInteractionsStreamRulesTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void completedEvent_marksComplete() {
        StreamTermination<GeminiInteractionsDtos.StreamEvent> term =
                GeminiInteractionsStreamRules.termination();
        term.observe(event("{\"event_type\":\"interaction.created\"}"));
        assertTrue(term.streamIncomplete(), "还没终止事件 = 未完成");
        term.observe(event("{\"event_type\":\"interaction.completed\"}"));
        assertFalse(term.streamIncomplete(), "interaction.completed = 完整");
    }

    @Test
    void cancelledEvent_marksComplete() {
        StreamTermination<GeminiInteractionsDtos.StreamEvent> term =
                GeminiInteractionsStreamRules.termination();
        term.observe(event("{\"event_type\":\"interaction.cancelled\"}"));
        assertFalse(term.streamIncomplete(), "取消也是收尾（不是截断）");
    }

    @Test
    void errorEvent_marksComplete() {
        StreamTermination<GeminiInteractionsDtos.StreamEvent> term =
                GeminiInteractionsStreamRules.termination();
        term.observe(event("{\"event_type\":\"error\",\"error\":{\"message\":\"boom\"}}"));
        assertFalse(term.streamIncomplete(), "错误事件也是收尾（错误本身另行抛）");
    }

    @Test
    void neverStopsEarly_soTrailingEventsAreNotLost() {
        StreamTermination<GeminiInteractionsDtos.StreamEvent> term =
                GeminiInteractionsStreamRules.termination();
        term.observe(event("{\"event_type\":\"interaction.completed\"}"));
        assertFalse(term.isFinal(),
                "不在终止事件处收手：终止事件之后可能还有尾随事件（最终用量 / 结束步骤）");
    }

    @Test
    void noTerminalEvent_isIncomplete() {
        StreamTermination<GeminiInteractionsDtos.StreamEvent> term =
                GeminiInteractionsStreamRules.termination();
        term.observe(event("{\"event_type\":\"step.delta\",\"index\":0,"
                + "\"delta\":{\"type\":\"text\",\"text\":\"半截\"}}"));
        assertTrue(term.streamIncomplete(), "读到 EOF 仍无终止事件 = 截断（半截回答冒充完整回答是事故）");
    }

    @Test
    void nullEvent_isIgnored() {
        StreamTermination<GeminiInteractionsDtos.StreamEvent> term =
                GeminiInteractionsStreamRules.termination();
        term.observe(null);
        assertTrue(term.streamIncomplete(), "空事件不改变判定");
    }

    private static GeminiInteractionsDtos.StreamEvent event(String json) {
        return MAPPER.readValue(json, GeminiInteractionsDtos.StreamEvent.class);
    }
}
