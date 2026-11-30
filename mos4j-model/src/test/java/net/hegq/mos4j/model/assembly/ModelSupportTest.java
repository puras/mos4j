package net.hegq.mos4j.model.assembly;

import net.hegq.mos4j.model.ModelKind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 方言 × kind 支持矩阵的守护：每一格都要有用例（表驱动）。
 *
 * <p>这张表是「装配期 fail-closed」的唯一依据——表错了，错的就是「哪些组合会被提前拒绝」。
 */
class ModelSupportTest {

    /** 矩阵真源（表驱动：改矩阵先改这里）。 */
    private static final Map<String, Set<ModelKind>> MATRIX = Map.of(
            "openai", Set.of(ModelKind.CHAT, ModelKind.EMBEDDING, ModelKind.SPEECH, ModelKind.ASR,
                    ModelKind.REALTIME),
            "anthropic", Set.of(ModelKind.CHAT),
            "gemini", Set.of(ModelKind.CHAT),
            "cohere", Set.of(ModelKind.RERANK),
            "dashscope", Set.of(ModelKind.IMAGE, ModelKind.VIDEO),
            "azure-doc", Set.of(ModelKind.FILE));

    @Test
    @DisplayName("矩阵的每一格：支持关系与真源表一致")
    void everyCellMatchesTheTruthTable() {
        for (Map.Entry<String, Set<ModelKind>> entry : MATRIX.entrySet()) {
            String dialect = entry.getKey();
            for (ModelKind kind : ModelKind.values()) {
                boolean expected = entry.getValue().contains(kind);
                assertEquals(expected, ModelSupport.supports(dialect, kind),
                        "矩阵格子错了: " + dialect + " × " + kind);
            }
        }
    }

    @Test
    @DisplayName("方言清单：chat 方言来自 Protocol，只有 rerank 面的方言单独登记")
    void theDialectListIsComplete() {
        assertTrue(ModelSupport.dialects().containsAll(MATRIX.keySet()),
                "矩阵里登记的方言都要在方言清单里: " + ModelSupport.dialects());
        assertTrue(ModelSupport.dialects().containsAll(Protocol.ids()),
                "有 chat 面的方言都要在方言清单里: " + Protocol.ids());
        assertFalse(ModelSupport.dialects().contains(""), "清单里不该有空名字");
    }

    @Test
    @DisplayName("kind → 方言：rerank 只有 Cohere 风格一家，图像 / 视频目前只有百炼原生")
    void dialectsByKind() {
        assertEquals(Set.of("cohere"), ModelSupport.dialects(ModelKind.RERANK));
        assertEquals(Set.of("openai"), ModelSupport.dialects(ModelKind.EMBEDDING));
        assertEquals(Set.of("openai"), ModelSupport.dialects(ModelKind.SPEECH));
        assertEquals(Set.of("openai"), ModelSupport.dialects(ModelKind.ASR));
        assertEquals(Set.of("dashscope"), ModelSupport.dialects(ModelKind.IMAGE));
        assertEquals(Set.of("dashscope"), ModelSupport.dialects(ModelKind.VIDEO));
        assertEquals(Set.of("azure-doc"), ModelSupport.dialects(ModelKind.FILE));
        assertEquals(Set.of("openai"), ModelSupport.dialects(ModelKind.REALTIME));
        assertEquals(Set.of("openai", "anthropic", "gemini"), ModelSupport.dialects(ModelKind.CHAT));
    }

    @Test
    @DisplayName("矩阵与 Protocol 的 kind 表一致（同一份真源，不许各抄一份）")
    void matrixAgreesWithProtocol() {
        for (Protocol protocol : Protocol.values()) {
            assertEquals(protocol.kinds(), ModelSupport.kinds(protocol.id()),
                    "方言 " + protocol.id() + " 的 kind 表与矩阵不一致");
        }
    }

    @Test
    @DisplayName("未支持的组合 fail-closed，并把整张矩阵打出来")
    void anUnsupportedCombinationFailsClosed() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> ModelSupport.require("gemini", ModelKind.RERANK));

        assertTrue(error.getMessage().contains("gemini"), "报错要说清是哪个方言");
        assertTrue(error.getMessage().contains("RERANK"), "报错要说清是哪个 kind");
        assertTrue(error.getMessage().contains("当前矩阵"), "报错要带整张矩阵");
        assertTrue(error.getMessage().contains("cohere"), "矩阵里要能看到真正提供该 kind 的方言");
    }

    @Test
    @DisplayName("未知方言 fail-closed，并列出已知方言")
    void anUnknownDialectFailsClosed() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> ModelSupport.require("llama.cpp", ModelKind.CHAT));

        assertTrue(error.getMessage().contains("llama.cpp"), "报错要说清是哪个方言");
        assertTrue(error.getMessage().contains("openai"), "报错要列出已知方言");
    }

    @Test
    @DisplayName("方言 id 常量与 Protocol 同源（不许各抄一份）")
    void dialectConstantsMatchTheProtocol() {
        assertEquals(Protocol.OPENAI.id(), ModelSupport.OPENAI);
    }

    @Test
    @DisplayName("require 通过：支持组合不报错")
    void aSupportedCombinationPasses() {
        ModelSupport.require("openai", ModelKind.EMBEDDING);
        ModelSupport.require("cohere", ModelKind.RERANK);
        ModelSupport.require("openai", ModelKind.CHAT);
        ModelSupport.require("dashscope", ModelKind.IMAGE);
        ModelSupport.require("dashscope", ModelKind.VIDEO);
    }

    @Test
    @DisplayName("缺省模型名按 kind 分组（表驱动）")
    void defaultModelNamesByKind() {
        assertEquals("gpt-4o-mini", Protocol.OPENAI.defaultModel(ModelKind.CHAT));
        assertEquals("text-embedding-3-small", Protocol.OPENAI.defaultModel(ModelKind.EMBEDDING));
        assertEquals("tts-1", Protocol.OPENAI.defaultModel(ModelKind.SPEECH));
        assertEquals("whisper-1", Protocol.OPENAI.defaultModel(ModelKind.ASR));
        assertEquals("gpt-realtime", Protocol.OPENAI.defaultModel(ModelKind.REALTIME));
        assertEquals("claude-sonnet-4-5", Protocol.ANTHROPIC.defaultModel(ModelKind.CHAT));
        assertEquals("gemini-2.0-flash", Protocol.GEMINI.defaultModel(ModelKind.CHAT));

        // 无参版 = CHAT（兼容旧调用方）
        assertEquals(Protocol.OPENAI.defaultModel(ModelKind.CHAT), Protocol.OPENAI.defaultModel());
    }

    @Test
    @DisplayName("缺省模型名对本方言不提供的 kind fail-closed（不拿别的 kind 的名字凑）")
    void aMissingDefaultModelFailsClosed() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> Protocol.GEMINI.defaultModel(ModelKind.RERANK));

        assertTrue(error.getMessage().contains("gemini"), "报错要说清是哪个方言");
        assertTrue(error.getMessage().contains("支持"), "报错要列出本方言支持的 kind");
    }

    @Test
    @DisplayName("协议名大小写不敏感；空白与 null 是「没给」")
    void protocolLookupIsLenientAboutCase() {
        assertEquals(Protocol.OPENAI, Protocol.fromId("OpenAI"));
        assertEquals(Protocol.OPENAI, Protocol.fromId("  openai  "));

        assertThrows(IllegalArgumentException.class, () -> Protocol.fromId(null));
        assertThrows(IllegalArgumentException.class, () -> Protocol.fromId("  "));
        assertEquals(List.of("openai", "anthropic", "gemini"), Protocol.ids());
    }
}
