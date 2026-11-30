package net.hegq.mos4j.model.assembly;

import net.hegq.mos4j.model.catalog.ModelRegistry;
import net.hegq.mos4j.model.chat.ChatModel;
import net.hegq.mos4j.model.chat.Message;
import net.hegq.mos4j.model.chat.Request;
import net.hegq.mos4j.model.decorate.ChatModelDecorator;
import net.hegq.mos4j.model.protocol.anthropic.chat.AnthropicChatModel;
import net.hegq.mos4j.model.protocol.gemini.GeminiInteractionsModel;
import net.hegq.mos4j.model.protocol.gemini.generatecontent.GeminiGenerateContentModel;
import net.hegq.mos4j.model.protocol.openai.chat.OpenAiChatModel;
import net.hegq.mos4j.model.support.FakeModelServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 模型域装配真源的守护用例（协议 / 连接配置 / 标准工厂 / 标准注册表）。
 *
 * <p><b>守的是什么</b>：协议清单、提供方 id、环境变量名、缺省模型名、配置键名
 * 只允许有一份（{@code net.hegq.mos4j.model.assembly}）。门面、CLI、starter 与示例都从这里派生，
 * 各自再抄一份就迟早漂移（CLI 写 {@code gemini}、starter 拼成 {@code Gemini}、示例写第三种）。
 *
 * <p><b>守的边界</b>：模型域只装配——不读环境变量、不要求密钥、不装装饰器；
 * 这些是宿主策略（{@code Mos4j.defaultModel} 与 starter 那一层）的活。
 */
class AssemblyTruthTest {

    // ------------------------------------------------------------------ 协议

    @Test
    void protocolListIsTheSingleSource() {
        assertEquals(List.of("openai", "anthropic", "gemini", "gemini-generatecontent"),
                Protocol.ids(), "协议清单只有一份，顺序即注册表顺序");
        assertEquals("openai", Protocol.OPENAI.id());
        assertEquals("anthropic", Protocol.ANTHROPIC.id());
        assertEquals("gemini", Protocol.GEMINI.id());
        assertEquals("gemini-generatecontent", Protocol.GEMINI_GENERATE_CONTENT.id(),
                "旧方言有自己的协议 id（不与主线共用一个名字）");
    }

    @Test
    void protocolCarriesEnvNames() {
        assertEquals("OPENAI_API_KEY", Protocol.OPENAI.apiKeyEnv());
        assertEquals("OPENAI_BASE_URL", Protocol.OPENAI.baseUrlEnv());
        assertEquals("OPENAI_MODEL", Protocol.OPENAI.modelEnv());
        assertEquals("ANTHROPIC_API_KEY", Protocol.ANTHROPIC.apiKeyEnv());
        assertEquals("GEMINI_API_KEY", Protocol.GEMINI.apiKeyEnv());
        assertEquals("GEMINI_GENERATE_CONTENT_API_KEY",
                Protocol.GEMINI_GENERATE_CONTENT.apiKeyEnv());
    }

    @Test
    void fromIdIsCaseInsensitive() {
        assertEquals(Protocol.OPENAI, Protocol.fromId("openai"));
        assertEquals(Protocol.OPENAI, Protocol.fromId("OpenAI"));
        assertEquals(Protocol.ANTHROPIC, Protocol.fromId("  Anthropic "));
        assertEquals(Protocol.GEMINI, Protocol.fromId("GEMINI"));
        assertEquals(Protocol.GEMINI_GENERATE_CONTENT,
                Protocol.fromId("GEMINI-GENERATECONTENT"));
    }

    @Test
    void unknownProtocolFailsClosed() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> Protocol.fromId("llama.cpp-自造协议"));
        assertTrue(error.getMessage().contains("支持"), error.getMessage());
        assertTrue(error.getMessage().contains("openai"), error.getMessage());

        assertThrows(IllegalArgumentException.class, () -> Protocol.fromId(null),
                "没给协议也是未知协议（不静默挑一个默认协议）");
    }

    // ------------------------------------------------------------------ 连接配置

    @Test
    void providerConfigReadsTheFixedKeys() {
        ProviderConfig config = ProviderConfig.from(Map.of(
                ProviderConfig.KEY_API_KEY, "k-123",
                ProviderConfig.KEY_BASE_URL, "http://127.0.0.1:9/v1",
                ProviderConfig.KEY_MODEL, "m-x"));

        assertEquals("k-123", config.apiKey());
        assertEquals("http://127.0.0.1:9/v1", config.baseUrl());
        assertEquals("m-x", config.model());
    }

    @Test
    void providerConfigRoundTripsAndSkipsBlanks() {
        ProviderConfig config = ProviderConfig.of("k", "u", "m");
        assertEquals(Map.of(ProviderConfig.KEY_API_KEY, "k",
                        ProviderConfig.KEY_BASE_URL, "u",
                        ProviderConfig.KEY_MODEL, "m"),
                config.toMap());

        assertTrue(ProviderConfig.of("  ", null, "").toMap().isEmpty(),
                "空值不写进配置表：塞空串等于对协议层谎称「有鉴权、值是空」");
        assertEquals(null, ProviderConfig.from(null).apiKey(), "没给配置表 = 空配置");
    }

    @Test
    void providerConfigMasksTheSecret() {
        String text = ProviderConfig.of("sk-secret-value", "http://x/v1", "m").toString();

        assertFalse(text.contains("sk-secret-value"), "配置对象不该有「一 print 就泄密」的形状: " + text);
        assertTrue(text.contains("***"), text);
    }

    // ------------------------------------------------------------------ 标准工厂

    @Test
    void chatModelsProduceBareModelsWithProviderIds() {
        assertEquals("openai",
                ChatModels.of(Protocol.OPENAI, ProviderConfig.of("k", null, "m")).provider());
        assertEquals("anthropic",
                ChatModels.of(Protocol.ANTHROPIC, ProviderConfig.of("k", null, "m")).provider());
        assertEquals("gemini",
                ChatModels.of(Protocol.GEMINI, ProviderConfig.of("k", null, "m")).provider());
        assertEquals("gemini-generatecontent",
                ChatModels.of(Protocol.GEMINI_GENERATE_CONTENT, ProviderConfig.of("k", null, "m"))
                        .provider());

        assertInstanceOf(OpenAiChatModel.class,
                ChatModels.of(Protocol.OPENAI, ProviderConfig.of("k", null, "m")));
        assertInstanceOf(AnthropicChatModel.class,
                ChatModels.of(Protocol.ANTHROPIC, ProviderConfig.of("k", null, "m")));
        assertInstanceOf(GeminiInteractionsModel.class,
                ChatModels.of(Protocol.GEMINI, ProviderConfig.of("k", null, "m")));
        assertInstanceOf(GeminiGenerateContentModel.class,
                ChatModels.of(Protocol.GEMINI_GENERATE_CONTENT, ProviderConfig.of("k", null, "m")));
    }

    @Test
    void chatModelsDoNotDecorateOnTheirOwn() {
        ChatModel model = ChatModels.of(Protocol.OPENAI, ProviderConfig.of("k", null, "m"));

        assertFalse(model instanceof ChatModelDecorator,
                "工厂只装配裸模型：横切能力（重试 / 超时 / 降级 / 观测）由调用方显式叠加");
    }

    @Test
    void chatModelsDoNotRequireAKey() {
        // 模型域不替宿主决定「密钥必需与否」：无密钥也得能装出来（本地无鉴权端点）。
        // 模型名是必填项，密钥不是——两件事分开。
        assertEquals("openai", ChatModels.of(Protocol.OPENAI, ProviderConfig.of(null, null, "m")).provider());
    }

    @Test
    void nullProtocolFailsClosed() {
        assertThrows(IllegalArgumentException.class, () -> ChatModels.of(null, ProviderConfig.of("k", null, "m")));
    }

    // ------------------------------------------------------------------ 模型名是必填项

    @Test
    void missingModelNameFailsClosed() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> ChatModels.of(Protocol.OPENAI, ProviderConfig.of("k", null, null)));

        assertTrue(error.getMessage().contains("模型名"), error.getMessage());
        assertTrue(error.getMessage().contains("OPENAI_MODEL"),
                "报错要点名该设哪个环境变量: " + error.getMessage());
    }

    @Test
    void givenModelNameReachesTheWire() throws IOException {
        try (FakeModelServer server = new FakeModelServer()) {
            server.respondJson("""
                    {"choices":[{"index":0,"message":{"role":"assistant","content":"好"},
                    "finish_reason":"stop"}]}
                    """);

            ChatModels.of(Protocol.OPENAI, ProviderConfig.of("k", server.baseUrl(), "my-model"))
                    .chat(Request.ofUser("问"));

            assertTrue(server.lastRequestBody().contains("my-model"), server.lastRequestBody());
        }
    }

    @Test
    void blankModelNameFailsClosed() {
        assertThrows(IllegalArgumentException.class,
                () -> ChatModels.of(Protocol.OPENAI, ProviderConfig.of("k", null, "  ")),
                "只给空白等于没给（不能悄悄变成一个瞎猜的名字）");
    }

    // ------------------------------------------------------------ GenerateContent 逃生阀

    @Test
    void geminiGenerateContentRequiresFinishByDefault() {
        GeminiGenerateContentModel model =
                ChatModels.ofGeminiGenerateContent(ProviderConfig.of("k", null, "m"));

        assertTrue(model.requireFinish(), "缺省要求结束原因（缺 finishReason 即按截断处理）");
    }

    @Test
    void geminiGenerateContentEscapeHatchIsReal() {
        GeminiGenerateContentModel model =
                ChatModels.ofGeminiGenerateContent(ProviderConfig.of("k", null, "m"), false);

        assertFalse(model.requireFinish(), "逃生阀必须真的关掉要求（不是被忽略的旋钮）");
    }

    @Test
    void perProtocolEntriesReturnTheConcreteType() {
        // 协议在编译期定死时走这三个入口：名字直白，且不用强转就能用协议专属能力。
        OpenAiChatModel openai = ChatModels.ofOpenAI(ProviderConfig.of("k", null, "m"));
        AnthropicChatModel anthropic = ChatModels.ofAnthropic(ProviderConfig.of("k", null, "m"));
        GeminiInteractionsModel gemini = ChatModels.ofGemini(ProviderConfig.of("k", null, "m"));
        GeminiGenerateContentModel legacy =
                ChatModels.ofGeminiGenerateContent(ProviderConfig.of("k", null, "m"));

        assertEquals("openai", openai.provider());
        assertEquals("anthropic", anthropic.provider());
        assertEquals("gemini", gemini.provider());
        assertEquals("gemini-generatecontent", legacy.provider());
        assertTrue(legacy.requireFinish());
    }

    @Test
    void perProtocolEntriesAndTheGenericOneAgree() {
        ProviderConfig config = ProviderConfig.of("k", null, "m");

        assertEquals(ChatModels.ofOpenAI(config).provider(),
                ChatModels.of(Protocol.OPENAI, config).provider());
        assertEquals(ChatModels.ofAnthropic(config).provider(),
                ChatModels.of(Protocol.ANTHROPIC, config).provider());
        assertEquals(ChatModels.ofGeminiGenerateContent(config).requireFinish(),
                ((GeminiGenerateContentModel) ChatModels.of(Protocol.GEMINI_GENERATE_CONTENT, config))
                        .requireFinish(),
                "泛型入口与专用入口是同一套装配（不缺省改行为）");
    }

    // ------------------------------------------------------------------ 标准注册表

    @Test
    void standardRegistryMapsTheStandardProtocols() {
        ModelRegistry<ChatModel> registry = ChatModels.standardRegistry();

        assertEquals(List.of("anthropic", "gemini", "gemini-generatecontent", "openai"),
                registry.names(), "注册表只做名字 → 工厂的映射，四个标准协议都在");
        assertTrue(registry.contains("openai"));
        assertFalse(registry.contains("llama.cpp"));
    }

    @Test
    void standardRegistryCreatesBareModels() throws Exception {
        ChatModel model = ChatModels.standardRegistry().create("openai", Map.of(
                ProviderConfig.KEY_API_KEY, "k",
                ProviderConfig.KEY_MODEL, "m-x"));

        assertInstanceOf(OpenAiChatModel.class, model);
        assertEquals("openai", model.provider());
        assertFalse(model instanceof ChatModelDecorator, "注册表不装装饰器");
    }

    @Test
    void standardRegistryFailsClosedOnUnknownNames() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> ChatModels.standardRegistry().create("llama.cpp", Map.of()));

        assertTrue(error.getMessage().contains("已注册"), error.getMessage());
    }

    @Test
    void standardRegistryPassesConfigThrough() throws Exception {
        try (FakeModelServer server = new FakeModelServer()) {
            server.respondJson("""
                    {"choices":[{"index":0,"message":{"role":"assistant","content":"好"},
                    "finish_reason":"stop"}]}
                    """);

            ChatModels.standardRegistry().create("openai", Map.of(
                            ProviderConfig.KEY_API_KEY, "k",
                            ProviderConfig.KEY_BASE_URL, server.baseUrl(),
                            ProviderConfig.KEY_MODEL, "my-model"))
                    .chat(Request.ofUser("问"));

            assertTrue(server.lastRequestBody().contains("my-model"),
                    "配置表里的模型名要真的进请求体: " + server.lastRequestBody());
            assertEquals("Bearer k", server.lastAuthHeader(), "密钥要真的进鉴权头");
        }
    }

    @Test
    void standardRegistryFailsClosedWhenModelNameIsMissing() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> ChatModels.standardRegistry().create("gemini", null));

        assertTrue(error.getMessage().contains("模型名"), error.getMessage());
    }

    @Test
    void registeredModelsStillSpeakProtocol() throws Exception {
        // 注册表造出来的模型要能真的说话（构造级断言 + 本地假端点，不出网）。
        try (FakeModelServer server = new FakeModelServer()) {
            server.respondJson("""
                    {"choices":[{"index":0,"message":{"role":"assistant","content":"好"},
                    "finish_reason":"stop"}]}
                    """);

            var response = ChatModels.standardRegistry().create("openai", Map.of(
                            ProviderConfig.KEY_API_KEY, "k",
                            ProviderConfig.KEY_BASE_URL, server.baseUrl(),
                            ProviderConfig.KEY_MODEL, "my-model"))
                    .chat(Request.ofUser("问"));

            assertEquals("好", response.message().content());
            assertEquals(Message.assistant("好").content(), response.message().content());
        }
    }
}
