package net.hegq.mos4j.model.assembly;

import net.hegq.mos4j.model.ModelKind;
import net.hegq.mos4j.model.asr.TranscribeModel;
import net.hegq.mos4j.model.speech.SpeechModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TTS / ASR 两族的装配与矩阵守护。
 *
 * <p>矩阵是装配真源：未支持的组合必须在装配期 fail-closed，而不是运行时 404。
 */
class SpeechAssemblyTest {

    @Test
    @DisplayName("矩阵：openai 提供 TTS 与 ASR，其余方言没有")
    void matrixCoversTheNewKinds() {
        assertTrue(ModelSupport.supports("openai", ModelKind.SPEECH));
        assertTrue(ModelSupport.supports("openai", ModelKind.ASR));
        assertEquals(Set.of(ModelKind.SPEECH, ModelKind.ASR),
                ModelSupport.kinds("openai").stream()
                        .filter(kind -> kind == ModelKind.SPEECH || kind == ModelKind.ASR)
                        .collect(java.util.stream.Collectors.toSet()));
        assertTrue(!ModelSupport.supports("anthropic", ModelKind.SPEECH));
        assertTrue(!ModelSupport.supports("gemini", ModelKind.ASR));
    }

    @Test
    @DisplayName("文件解析这一格：Azure 文档智能开了（异步提交 + 轮询）")
    void fileKindIsOpenForAzureDocument() {
        assertTrue(ModelSupport.supports("azure-doc", ModelKind.FILE));
        assertTrue(!ModelSupport.supports("openai", ModelKind.FILE));
        assertEquals(java.util.List.of("azure-doc"), FileModels.standardRegistry().names());
    }

    @Test
    @DisplayName("装配：不给模型名就 fail-closed（不猜各家账号上已开通的模型）")
    void assemblyWithoutModelNameFailsClosed() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> SpeechModels.of(Protocol.OPENAI, new ProviderConfig("k", null, null)));
        assertTrue(error.getMessage().contains("模型名"), error.getMessage());
        assertTrue(error.getMessage().contains("OPENAI_MODEL"),
                "报错要点名该设哪个环境变量: " + error.getMessage());
    }

    @Test
    @DisplayName("装配：宿主给了模型名就用宿主给的")
    void assemblyUsesTheHostModelName() {
        SpeechModel speech = SpeechModels.of(Protocol.OPENAI, new ProviderConfig("k", null, "my-tts"));
        assertEquals("my-tts", ((net.hegq.mos4j.model.protocol.openai.speech.OpenAiSpeechModel) speech).model());

        TranscribeModel asr = TranscribeModels.of(Protocol.OPENAI, new ProviderConfig("k", null, "my-asr"));
        assertEquals("my-asr",
                ((net.hegq.mos4j.model.protocol.openai.asr.OpenAiTranscribeModel) asr).model());
    }

    @Test
    @DisplayName("装配：不支持的方言 fail-closed，并列出矩阵")
    void unsupportedDialectFailsClosed() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> SpeechModels.of(Protocol.ANTHROPIC, new ProviderConfig("k", null, null)));
        assertTrue(error.getMessage().contains("矩阵"), error.getMessage());
        assertTrue(error.getMessage().contains("openai"), error.getMessage());
    }

    @Test
    @DisplayName("注册表：只登记真有适配器的方言")
    void registryOnlyHasRealAdapters() {
        assertEquals(java.util.List.of("openai"), SpeechModels.standardRegistry().names());
        assertEquals(java.util.List.of("openai"), TranscribeModels.standardRegistry().names());
    }

    @Test
    @DisplayName("注册表：按名字能装配出裸模型")
    void registryCreatesModels() throws Exception {
        SpeechModel model = SpeechModels.standardRegistry().create("openai", Map.of("model", "tts-1"));
        assertEquals("openai", model.provider());
    }
}
