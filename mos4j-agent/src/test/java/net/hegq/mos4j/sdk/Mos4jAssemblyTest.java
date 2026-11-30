package net.hegq.mos4j.sdk;

import net.hegq.mos4j.model.assembly.Protocol;
import net.hegq.mos4j.model.chat.ChatModel;
import net.hegq.mos4j.model.chat.Request;
import net.hegq.mos4j.model.decorate.LoggingChatModel;
import net.hegq.mos4j.model.protocol.gemini.GeminiInteractionsModel;
import net.hegq.mos4j.model.protocol.gemini.generatecontent.GeminiGenerateContentModel;
import net.hegq.mos4j.model.protocol.openai.chat.OpenAiChatModel;
import net.hegq.mos4j.model.protocol.openai.chat.OpenAiConfig;
import net.hegq.mos4j.sdk.test.FakeModelServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 门面装配口径的守护用例（协议适配层 + 环境变量兜底 + 密钥校验 + Describe 提供方）。
 *
 * <p><b>守的是什么</b>：
 * <ul>
 *   <li>{@code Mos4j.Protocol} 只是模型域 {@link Protocol} 的适配层——两者必须一一对应，
 *       否则门面与 starter 会跟模型域说不同的协议名；</li>
 *   <li>宿主策略留在门面这一层：读环境变量兜底、密钥必需与否；
 *       模型域只装配（不读环境、不要求密钥）；</li>
 *   <li>Describe 报提供方 id（{@code openai} / {@code anthropic} / {@code gemini}），
 *       套了装饰器也不变——快照要回答「跟谁说话」，不是「哪个类」。</li>
 * </ul>
 */
class Mos4jAssemblyTest {

    private Path tempDir() throws IOException {
        return Files.createDirectories(Path.of("target", "test-tmp", "assembly-" + System.nanoTime()));
    }

    // ------------------------------------------------------------------ 协议适配层

    @Test
    void facadeProtocolIsBoundToTheModelDomainProtocol() {
        assertEquals(Protocol.OPENAI, Mos4j.Protocol.OPENAI.toProtocol());
        assertEquals(Protocol.ANTHROPIC, Mos4j.Protocol.ANTHROPIC.toProtocol());
        assertEquals(Protocol.GEMINI, Mos4j.Protocol.GEMINI.toProtocol());

        for (Protocol protocol : Protocol.values()) {
            assertEquals(Mos4j.Protocol.valueOf(protocol.name()),
                    Mos4j.Protocol.fromProtocol(protocol),
                    "门面协议与模型域协议必须一一对应: " + protocol);
        }
    }

    @Test
    void facadeProtocolResolvesById() {
        assertEquals(Mos4j.Protocol.GEMINI, Mos4j.Protocol.fromId("gemini"));
        assertEquals(Mos4j.Protocol.GEMINI, Mos4j.Protocol.fromId("Gemini"));
        assertEquals(Mos4j.Protocol.OPENAI, Mos4j.Protocol.fromId(" openai "));

        assertThrows(IllegalArgumentException.class, () -> Mos4j.Protocol.fromId("llama.cpp"),
                "未知协议 fail-closed（不静默挑一个默认协议）");
    }

    @Test
    void facadeProtocolListsTheSameIds() {
        assertEquals(Protocol.ids(), Mos4j.Protocol.ids(),
                "报错时照抄的协议清单也必须是同一份");
    }

    // ------------------------------------------------------------------ 环境变量兜底与密钥校验

    @Test
    void defaultModelFallsBackToEnv() throws IOException {
        try (FakeModelServer server = new FakeModelServer()) {
            server.respondJson("""
                    {"choices":[{"index":0,"message":{"role":"assistant","content":"好"},
                    "finish_reason":"stop"}]}
                    """);

            ChatModel model = Mos4j.defaultModel(Mos4j.Protocol.OPENAI, null, server.baseUrl(),
                    null, Map.of("OPENAI_API_KEY", "k-env", "OPENAI_MODEL", "model-from-env"));

            model.chat(Request.ofUser("问"));

            assertTrue(server.lastRequestBody().contains("model-from-env"),
                    "环境变量兜底要真的落到请求里: " + server.lastRequestBody());
            assertEquals("Bearer k-env", server.lastHeader("Authorization"));
        }
    }

    @Test
    void defaultModelFailsClosedWithoutAModelName() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> Mos4j.defaultModel(Mos4j.Protocol.OPENAI, "k", null, null, Map.of()));

        assertTrue(error.getMessage().contains("模型名"), error.getMessage());
        assertTrue(error.getMessage().contains("OPENAI_MODEL"),
                "报错要点名该设哪个环境变量: " + error.getMessage());
    }

    @Test
    void defaultModelRequiresAKey() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> Mos4j.defaultModel(Mos4j.Protocol.OPENAI, null, null, null, Map.of()));

        assertTrue(error.getMessage().contains("OPENAI_API_KEY"), error.getMessage());

        assertThrows(IllegalStateException.class,
                () -> Mos4j.defaultModel(Mos4j.Protocol.ANTHROPIC, "  ", null, null, Map.of()),
                "空白密钥等于没给密钥");
    }

    @Test
    void defaultModelKeepsTheGeminiEscapeHatch() {
        GeminiGenerateContentModel model = (GeminiGenerateContentModel)
                Mos4j.defaultModel(Mos4j.Protocol.GEMINI_GENERATE_CONTENT,
                        "k", null, "m", Map.of(), false);

        assertFalse(model.requireFinish(), "逃生阀要真的传到模型上（不是被静默忽略的旋钮）");
    }

    @Test
    void requireFinishOnANonGeminiProtocolFailsFast() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> Mos4j.defaultModel(Mos4j.Protocol.OPENAI, "k", null, "m", Map.of(), false));

        assertTrue(error.getMessage().contains("requireFinish"), error.getMessage());
        assertTrue(error.getMessage().contains("gemini-generatecontent"), error.getMessage());
    }

    // ------------------------------------------------------------------ Describe 提供方

    @Test
    void describeReportsTheProviderId() throws Exception {
        Mos4j mos4j = Mos4j.builder()
                .protocol(Mos4j.Protocol.GEMINI)
                .apiKey("k")
                .model("m")
                .fileTools(false)
                .logDir(tempDir().resolve("sessions"))
                .env(Map.of())
                .build();

        assertEquals("gemini", mos4j.agent().describe().modelProvider(),
                "Describe 报提供方 id（协议名），不是实现类名");
    }

    @Test
    void describeKeepsTheProviderIdUnderDecorators() throws Exception {
        ChatModel decorated = new LoggingChatModel(
                new OpenAiChatModel(OpenAiConfig.of("k", null, "m")), record -> {
                });

        Mos4j mos4j = Mos4j.builder()
                .model(decorated)
                .fileTools(false)
                .logDir(tempDir().resolve("sessions"))
                .env(Map.of())
                .build();

        assertEquals("openai", mos4j.agent().describe().modelProvider(),
                "套了装饰器之后提供方不变（变的只是类名）");
    }

    /** 宿主自带的模型（没有协议概念，如实报自己的类名）。 */
    private static final class HostModel implements ChatModel {

        @Override
        public net.hegq.mos4j.model.chat.Response chat(Request request) {
            return new net.hegq.mos4j.model.chat.Response(
                    net.hegq.mos4j.model.chat.Message.assistant("好"), null, "stop");
        }

        @Override
        public net.hegq.mos4j.model.chat.Response chat(Request request,
                                                       net.hegq.mos4j.core.CancellationToken cancellation) {
            return chat(request);
        }

        @Override
        public net.hegq.mos4j.model.chat.Response chatStream(Request request,
                                                             net.hegq.mos4j.model.chat.StreamEmitter emitter) {
            return chat(request);
        }

        @Override
        public net.hegq.mos4j.model.chat.Response chatStream(Request request,
                                                             net.hegq.mos4j.model.chat.StreamEmitter emitter,
                                                             net.hegq.mos4j.core.CancellationToken cancellation) {
            return chat(request);
        }

        @Override
        public java.util.Set<net.hegq.mos4j.model.chat.Capability> capabilities() {
            return java.util.Set.of();
        }
    }

    @Test
    void hostSuppliedModelsReportTheirOwnClass() throws Exception {
        Mos4j mos4j = Mos4j.builder()
                .model(new HostModel())
                .fileTools(false)
                .logDir(tempDir().resolve("sessions"))
                .env(Map.of())
                .build();

        assertEquals("HostModel", mos4j.agent().describe().modelProvider(),
                "宿主自带的模型如实报自己的类名（不假装是哪家协议）");
    }

    @Test
    void defaultModelProducesTheConcreteProtocolModel() {
        assertInstanceOf(OpenAiChatModel.class,
                Mos4j.defaultModel(Mos4j.Protocol.OPENAI, "k", null, "m", Map.of()));
        assertInstanceOf(GeminiInteractionsModel.class,
                Mos4j.defaultModel(Mos4j.Protocol.GEMINI, "k", null, "m", Map.of()));
        assertInstanceOf(GeminiGenerateContentModel.class,
                Mos4j.defaultModel(Mos4j.Protocol.GEMINI_GENERATE_CONTENT, "k", null, "m", Map.of()));
    }
}
