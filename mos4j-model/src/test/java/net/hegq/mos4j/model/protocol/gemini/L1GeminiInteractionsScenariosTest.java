package net.hegq.mos4j.model.protocol.gemini;

import net.hegq.mos4j.model.StatusError;
import net.hegq.mos4j.model.chat.Capability;
import net.hegq.mos4j.model.chat.ContentPart;
import net.hegq.mos4j.model.chat.Message;
import net.hegq.mos4j.model.chat.Request;
import net.hegq.mos4j.model.chat.Response;
import net.hegq.mos4j.model.chat.Role;
import net.hegq.mos4j.model.chat.StreamTruncatedException;
import net.hegq.mos4j.model.chat.Tool;
import net.hegq.mos4j.model.chat.ToolCall;
import net.hegq.mos4j.model.support.FakeModelServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Gemini Interactions（Google 当前对话主线）L1 场景。
 *
 * <p><b>关键守则</b>（与旧方言不同，别照抄旧测试的口径）：
 * <ul>
 *   <li>请求体是 {@code steps[]} 形状（{@code user_input} / {@code model_output} /
 *       {@code function_call} / {@code function_result}），不是 {@code contents[]}；</li>
 *   <li>模型名进<b>请求体</b>，路径固定是 {@code /interactions}（不带模型名）；</li>
 *   <li>结束判定看 {@code interaction.completed} 事件——没有它就是截断，
 *       不像旧方言那样拿 {@code finishReason} 猜；</li>
 *   <li>结构化输出的 {@code response_format} 是<b>顶层参数</b>（不在 generation_config 里）。</li>
 * </ul>
 */
class L1GeminiInteractionsScenariosTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private FakeModelServer server;
    private GeminiInteractionsModel model;

    @BeforeEach
    void setUp() throws IOException {
        server = new FakeModelServer();
        model = new GeminiInteractionsModel(
                GeminiInteractionsConfig.of("test-key", server.baseUrl(), "gemini-test"));
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    private static String corpus(String path) throws IOException {
        try (InputStream in = L1GeminiInteractionsScenariosTest.class.getResourceAsStream(path)) {
            assertNotNull(in, "语料缺失: " + path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    // ------------------------------------------------------------------ 流式

    @Test
    void i1_textStream_accumulatesTextDeltas() throws IOException {
        server.respondSse(corpus("/model/gemini/i1-text-stream.sse"));

        List<String> deltas = new ArrayList<>();
        Response response = model.chatStream(Request.ofUser("hi"),
                chunk -> deltas.add(chunk.delta() == null ? "" : chunk.delta()));

        assertEquals("Hello world", response.message().content());
        assertEquals("Hello world", String.join("", deltas), "增量拼接必须等于聚合 content");
        assertEquals("stop", response.finishReason(), "completed → 统一口径的 stop");
        assertEquals(5, response.usage().promptTokens());
        assertEquals(3, response.usage().completionTokens());
        assertEquals(8, response.usage().totalTokens());
    }

    @Test
    void i2_functionCall_assemblesArgumentsFromDeltas() throws IOException {
        server.respondSse(corpus("/model/gemini/i2-function-call.sse"));

        Response response = model.chatStream(Request.ofUser("calc"), chunk -> {
        });

        List<ToolCall> calls = response.message().toolCalls();
        assertNotNull(calls, "必须聚合出工具调用");
        assertEquals(1, calls.size());
        ToolCall call = calls.get(0);
        assertEquals("fc_1", call.id());
        assertEquals("calculator", call.name());
        assertEquals("{\"a\":1,\"b\":2}", call.args(), "args 是完整 JSON 文本");
        assertEquals(Response.FINISH_TOOL_CALLS, response.finishReason(),
                "completed + 有工具调用 → tool_calls（驱动层据此执行工具）");
    }

    @Test
    void i3_truncated_throwsWhenNoCompletedEvent() throws IOException {
        server.respondSse(corpus("/model/gemini/i3-truncated.sse"));

        StreamTruncatedException error = assertThrows(StreamTruncatedException.class,
                () -> model.chatStream(Request.ofUser("hi"), chunk -> {
                }));
        assertEquals("流式响应意外终止（未收到结束信号）", error.getMessage());
    }

    @Test
    void i_errorEvent_failsFastWithStatusError() {
        server.respondSse("""
                event: error
                data: {"event_type":"error","error":{"code":400,"message":"bad input"}}

                """);

        StatusError error = assertThrows(StatusError.class,
                () -> model.chatStream(Request.ofUser("hi"), chunk -> {
                }));
        assertEquals("gemini", error.provider());
        assertTrue(error.getMessage().contains("bad input"), "错误文本要带上服务端原因");
    }

    // ---------------------------------------------------------------- 非流式

    @Test
    void i_nonStream_parsesStepsAndUsage() throws IOException {
        server.respondJson("""
                {"id":"int_4","status":"completed",
                 "steps":[{"type":"model_output","content":[{"type":"text","text":"你好"}]}],
                 "usage":{"total_input_tokens":6,"total_output_tokens":2,"total_tokens":8,
                   "total_cached_tokens":2}}
                """);

        Response response = model.chat(Request.ofUser("hi"));

        assertEquals("你好", response.message().content());
        assertEquals("stop", response.finishReason());
        assertEquals(6, response.usage().promptTokens());
        assertEquals(2, response.usage().completionTokens());
        assertEquals(8, response.usage().totalTokens());
        assertEquals(2, response.usage().details().input().cacheRead());
        // Interactions 口径：输入含缓存读 → freshInput = 输入 - 缓存读
        assertEquals(4, response.usage().freshInput());
    }

    @Test
    void i_nonStream_failedStatus_raisesStatusError() {
        server.respondJson("""
                {"id":"int_5","status":"failed",
                 "errors":[{"code":500,"message":"model exploded"}]}
                """);

        StatusError error = assertThrows(StatusError.class,
                () -> model.chat(Request.ofUser("hi")));
        assertTrue(error.getMessage().contains("model exploded"));
    }

    // -------------------------------------------------------------- 请求形状

    @Test
    void i_requestCarriesModelInBodyAndInteractionsPath() throws IOException {
        server.respondJson("""
                {"id":"int_6","status":"completed",
                 "steps":[{"type":"model_output","content":[{"type":"text","text":"ok"}]}]}
                """);

        model.chat(Request.ofUser("hi"));

        // 路径固定：Interactions 不带模型名
        assertEquals("/v1/interactions", server.lastPath());
        JsonNode body = JSON.readTree(server.lastRequestBody());
        assertEquals("gemini-test", body.get("model").asString(), "模型名进请求体");
        JsonNode step = body.get("input").get(0);
        assertEquals("user_input", step.get("type").asString(), "历史是步骤数组");
        assertEquals("hi", step.get("content").get(0).get("text").asString());
        assertEquals("text", step.get("content").get(0).get("type").asString());
        assertEquals("test-key", server.lastHeader("x-goog-api-key"), "Interactions 用 x-goog-api-key 鉴权");
        assertEquals("2026-05-20", server.lastHeader("api-revision"), "官方协议修订头");
    }

    @Test
    void i_systemInstruction_goesToTopLevel() throws IOException {
        server.respondJson("""
                {"id":"int_7","status":"completed",
                 "steps":[{"type":"model_output","content":[{"type":"text","text":"ok"}]}]}
                """);

        model.chat(new Request(
                List.of(Message.system("你是助手"), Message.user("hi")),
                null, null, null, null, null, null));

        JsonNode body = JSON.readTree(server.lastRequestBody());
        assertEquals("你是助手", body.get("system_instruction").asString(),
                "系统提示走顶层字段");
        assertEquals(1, body.get("input").size(), "系统消息不进步骤数组");
    }

    @Test
    void i_toolHistory_becomesFunctionCallAndResultSteps() throws IOException {
        server.respondJson("""
                {"id":"int_8","status":"completed",
                 "steps":[{"type":"model_output","content":[{"type":"text","text":"ok"}]}]}
                """);

        model.chat(new Request(
                List.of(Message.user("算一下"),
                        Message.assistant("", List.of(new ToolCall("fc_1", "calculator", "{\"a\":1}"))),
                        Message.toolResult("fc_1", "calculator", "3")),
                null, null, null, null, null, null));

        JsonNode input = JSON.readTree(server.lastRequestBody()).get("input");
        assertEquals(3, input.size());
        assertEquals("function_call", input.get(1).get("type").asString());
        assertEquals("fc_1", input.get(1).get("id").asString());
        assertEquals("calculator", input.get(1).get("name").asString());
        assertEquals(1, input.get(1).get("arguments").get("a").asInt(),
                "工具参数是对象（Interactions 的 function_call.arguments 是 JSON 对象）");
        assertEquals("function_result", input.get(2).get("type").asString());
        assertEquals("fc_1", input.get(2).get("call_id").asString());
        assertEquals("3", input.get(2).get("result").asString());
    }

    @Test
    void i_tools_goesToTopLevelAsFunctionDeclarations() throws IOException {
        server.respondJson("""
                {"id":"int_9","status":"completed",
                 "steps":[{"type":"model_output","content":[{"type":"text","text":"ok"}]}]}
                """);

        model.chat(new Request(
                List.of(Message.user("hi")),
                List.of(new Tool("calculator", "算一下", Map.of("type", "object"))),
                null, null, null, null, null));

        JsonNode tool = JSON.readTree(server.lastRequestBody()).get("tools").get(0);
        assertEquals("function", tool.get("type").asString());
        assertEquals("calculator", tool.get("name").asString());
        assertEquals("算一下", tool.get("description").asString());
        assertEquals("object", tool.get("parameters").get("type").asString());
    }

    @Test
    void i_structuredOutput_sendsTopLevelResponseFormat() throws IOException {
        server.respondJson("""
                {"id":"int_10","status":"completed",
                 "steps":[{"type":"model_output","content":[{"type":"text","text":"ok"}]}]}
                """);

        model.chat(new Request(
                List.of(Message.user("描述")),
                null, null, 64,
                Request.ResponseFormat.jsonSchema("answer",
                        Map.of("type", "object", "properties", Map.of("ok", Map.of("type", "boolean")))),
                null, null));

        JsonNode body = JSON.readTree(server.lastRequestBody());
        JsonNode format = body.get("response_format");
        assertNotNull(format, "response_format 是顶层参数（不在 generation_config 里）");
        assertEquals("text", format.get("type").asString());
        assertEquals("application/json", format.get("mime_type").asString());
        assertEquals("object", format.get("schema").get("type").asString());
        assertEquals("boolean", format.get("schema").get("properties").get("ok").get("type").asString());
        JsonNode generation = body.get("generation_config");
        assertEquals(64, generation.get("max_output_tokens").asInt(), "采样参数不受影响");
    }

    @Test
    void i_unsetSamplingParamsAreOmittedNotSentAsNull() throws IOException {
        server.respondJson("""
                {"id":"int_11","status":"completed",
                 "steps":[{"type":"model_output","content":[{"type":"text","text":"ok"}]}]}
                """);

        model.chat(Request.ofUser("hi"));

        JsonNode body = JSON.readTree(server.lastRequestBody());
        assertFalse(body.has("generation_config"), "没设采样参数就不该有这个键（不能发空对象）");
        assertFalse(body.has("response_format"), "没要求结构化就不该发 response_format");
        assertFalse(body.has("tools"), "没有工具就不该发 tools");
    }

    @Test
    void i_multimodal_imageMapsToContentBlock() throws IOException {
        server.respondJson("""
                {"id":"int_12","status":"completed",
                 "steps":[{"type":"model_output","content":[{"type":"text","text":"ok"}]}]}
                """);

        model.chat(new Request(
                List.of(new Message(Role.USER, null,
                        List.of(new ContentPart("image", null, null, "QUJD", null)),
                        null, null, null, null)),
                null, null, null, null, null, null));

        JsonNode content = JSON.readTree(server.lastRequestBody())
                .get("input").get(0).get("content").get(0);
        assertEquals("image", content.get("type").asString());
        assertEquals("QUJD", content.get("data").asString(), "base64 走 data");
        assertEquals("image/png", content.get("mime_type").asString(), "图片缺省 MIME 补 image/png");
    }

    @Test
    void i_multimodal_remoteImageUsesUri() throws IOException {
        server.respondJson("""
                {"id":"int_13","status":"completed",
                 "steps":[{"type":"model_output","content":[{"type":"text","text":"ok"}]}]}
                """);

        model.chat(new Request(
                List.of(new Message(Role.USER, null,
                        List.of(new ContentPart("image", null, "https://x/a.png", null, "image/png")),
                        null, null, null, null)),
                null, null, null, null, null, null));

        JsonNode content = JSON.readTree(server.lastRequestBody())
                .get("input").get(0).get("content").get(0);
        assertEquals("https://x/a.png", content.get("uri").asString(), "远程地址走 uri");
    }

    @Test
    void i_unknownPartTypeFailsFast() {
        server.respondJson("""
                {"id":"int_14","status":"completed",
                 "steps":[{"type":"model_output","content":[{"type":"text","text":"ok"}]}]}
                """);

        // 静默丢弃未知类型：宿主以为发了，实际没发
        assertThrows(IllegalArgumentException.class, () -> model.chat(new Request(
                List.of(new Message(Role.USER, null,
                        List.of(new ContentPart("video", null, null, null, null)),
                        null, null, null, null)),
                null, null, null, null, null, null)));
    }

    @Test
    void i_capabilityDeclarationsMatchWireImplementation() {
        assertTrue(model.capabilities().contains(Capability.STRUCTURED_OUTPUT),
                "声明了 STRUCTURED_OUTPUT 就必须真的会下发 response_format");
        assertTrue(model.capabilities().contains(Capability.FUNCTION_CALLING));
        assertTrue(model.capabilities().contains(Capability.STREAMING));
    }

    @Test
    void i_providerIdIsGemini() {
        assertEquals("gemini", model.provider(), "Interactions 的提供方 id 是 gemini（旧方言是 gemini-generatecontent）");
    }
}
