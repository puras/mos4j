package net.hegq.mos4j.model.protocol.gemini;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.StatusError;
import net.hegq.mos4j.model.Usage;
import net.hegq.mos4j.model.UsageDetails;
import net.hegq.mos4j.model.InputTokenDetails;
import net.hegq.mos4j.model.OutputTokenDetails;
import net.hegq.mos4j.model.chat.Capability;
import net.hegq.mos4j.model.chat.ChatModel;
import net.hegq.mos4j.model.chat.ContentPart;
import net.hegq.mos4j.model.chat.Message;
import net.hegq.mos4j.model.chat.Request;
import net.hegq.mos4j.model.chat.Response;
import net.hegq.mos4j.model.chat.Role;
import net.hegq.mos4j.model.chat.StreamAbortedException;
import net.hegq.mos4j.model.chat.StreamChunk;
import net.hegq.mos4j.model.chat.StreamEmitter;
import net.hegq.mos4j.model.chat.StreamTruncatedException;
import net.hegq.mos4j.model.chat.Tool;
import net.hegq.mos4j.model.chat.ToolCall;
import net.hegq.mos4j.model.transport.HttpTransport;
import net.hegq.mos4j.model.wire.SseEventReader;
import net.hegq.mos4j.model.wire.StreamTermination;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Gemini Interactions 协议适配器（Google 当前对话主线）。
 *
 * <p><b>与旧 GenerateContent 适配器不是一回事</b>，不能只换 URL：
 * <ul>
 *   <li>请求：{@code model} 进**请求体**（不在路径里），历史走 {@code input} 的
 *       {@code steps[]} 数组（{@code user_input} / {@code model_output} /
 *       {@code function_call} / {@code function_result}），系统提示走顶层
 *       {@code system_instruction}；</li>
 *   <li>响应：{@code id} / {@code status} / 类型化 {@code steps[]} / {@code usage}，
 *       <b>没有</b> {@code candidates[]}，也<b>没有</b> {@code finishReason}；</li>
 *   <li>流：SSE 事件按 {@code event_type} 分派（{@code step.delta} / {@code step.start} /
 *       {@code step.stop} / {@code interaction.completed} …），终止标记是
 *       {@code interaction.completed} 事件本身。</li>
 * </ul>
 *
 * <p><b>关键语义</b>：
 * <ul>
 *   <li>结束判定：流收到终止事件即完整；没收到 = 截断（{@link StreamTruncatedException}）。
 *       不需要旧协议那个「要求结束原因」逃生阀——Interactions 有显式终止事件。</li>
 *   <li>工具调用：{@code function_call} 步骤 → {@link ToolCall}；参数是**对象**，
 *       序列化成 JSON 文本放进 {@code args}（与旧协议同一口径：参数保持原始 JSON 文本）。</li>
 *   <li>用量：{@code total_input_tokens} 等直读；输入含缓存命中，
 *       {@code freshInput = 输入 - 缓存读}（与旧协议同口径）。</li>
 * </ul>
 */
public final class GeminiInteractionsModel implements ChatModel {

    /** 提供方标识（错误文本前缀 / Describe 快照报的协议名）。 */
    public static final String PROVIDER = "gemini";

    /** 结构化输出的 MIME 类型（Interactions 的 {@code response_format.mime_type}）。 */
    private static final String JSON_MIME_TYPE = "application/json";

    /** 响应格式的类型标记（Interactions 只有 {@code text} 一种可承载 JSON Schema 的形态）。 */
    private static final String RESPONSE_FORMAT_TEXT = "text";

    /** 工具类型标记。 */
    private static final String TOOL_TYPE_FUNCTION = "function";

    private final GeminiInteractionsConfig config;
    private final HttpTransport transport;
    private final ObjectMapper mapper;

    public GeminiInteractionsModel(GeminiInteractionsConfig config) {
        this(config, new HttpTransport(config == null ? null : config.normalized().timeout()));
    }

    public GeminiInteractionsModel(GeminiInteractionsConfig config, HttpTransport transport) {
        this.config = config.normalized();
        this.transport = transport;
        this.mapper = new ObjectMapper();
    }

    @Override
    public Set<Capability> capabilities() {
        return Set.of(Capability.FUNCTION_CALLING, Capability.STREAMING,
                Capability.STRUCTURED_OUTPUT, Capability.MULTIMODAL, Capability.REASONING);
    }

    /** 提供方 id（Describe 快照报它：协议名，不是类名）。 */
    @Override
    public String provider() {
        return PROVIDER;
    }

    // ---------------------------------------------------------------- 非流式

    @Override
    public Response chat(Request request) {
        return chat(request, CancellationToken.none());
    }

    @Override
    public Response chat(Request request, CancellationToken cancellation) {
        try {
            String body = mapper.writeValueAsString(buildRequest(request, false));
            HttpTransport.HttpResponseBody raw =
                    transport.send(config.interactionsUrl(), body, config.headers(), false, cancellation);
            GeminiInteractionsDtos.Interaction parsed;
            try (InputStream in = raw.body()) {
                parsed = mapper.readValue(in, GeminiInteractionsDtos.Interaction.class);
            }
            return toResponse(parsed);
        } catch (HttpTransport.TransportStatusException e) {
            throw new StatusError(PROVIDER, e.statusCode(), parseErrorBody(e.body()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("gemini: 请求被中断");
        } catch (IOException e) {
            throw new UncheckedIOException("gemini: 请求失败", e);
        }
    }

    // ------------------------------------------------------------------ 流式

    @Override
    public Response chatStream(Request request, StreamEmitter emitter) {
        return chatStream(request, emitter, CancellationToken.none());
    }

    @Override
    public Response chatStream(Request request, StreamEmitter emitter, CancellationToken cancellation) {
        Accumulator acc = new Accumulator();
        StreamTermination<GeminiInteractionsDtos.StreamEvent> term =
                GeminiInteractionsStreamRules.termination();
        try {
            String body = mapper.writeValueAsString(buildRequest(request, true));
            HttpTransport.HttpResponseBody raw =
                    transport.send(config.interactionsUrl(), body, config.headers(), true, cancellation);
            try (InputStream in = raw.body()) {
                SseEventReader.read(in, event -> {
                    cancellation.throwIfCancelled();
                    String data = event.data();
                    if (data == null || data.isBlank()) {
                        // 注释/空事件：无事发生（Interactions 不用 [DONE] 哨兵）
                        return true;
                    }
                    GeminiInteractionsDtos.StreamEvent parsed =
                            mapper.readValue(data, GeminiInteractionsDtos.StreamEvent.class);
                    parsed = withEventTypeFallback(parsed, event.event());
                    if (GeminiInteractionsStreamRules.EVENT_ERROR.equals(parsed.eventType())) {
                        throw new StatusError(PROVIDER, 0, errorText(parsed.error()));
                    }
                    term.observe(parsed);
                    acc.accept(parsed);
                    StreamChunk emitted = acc.lastEmitted;
                    if (emitted != null && emitter != null) {
                        try {
                            emitter.emit(emitted);
                        } catch (RuntimeException e) {
                            throw e;
                        } catch (Exception e) {
                            throw new StreamAbortedException("流式输出被中断", e);
                        }
                    }
                    return true;
                });
            }
        } catch (HttpTransport.TransportStatusException e) {
            throw new StatusError(PROVIDER, e.statusCode(), parseErrorBody(e.body()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("gemini: 流式请求被中断");
        } catch (IOException e) {
            throw new UncheckedIOException("gemini: 流式请求失败", e);
        }

        // M5（Interactions 侧）：终止事件即结束标记——收到 interaction.completed 即完整；
        // 流读完仍无终止事件 = 截断（半截回答冒充完整回答是事故）。
        if (term.streamIncomplete()) {
            throw new StreamTruncatedException();
        }
        return acc.toResponse();
    }

    // -------------------------------------------------------------- 响应归一

    /** 协议响应 → 统一四元组。 */
    private Response toResponse(GeminiInteractionsDtos.Interaction parsed) {
        String status = parsed.status();
        if ("failed".equals(status)) {
            throw new StatusError(PROVIDER, 0, errorText(parsed.errors()));
        }
        List<ToolCall> toolCalls = toolCallsOf(parsed.steps());
        String content = outputTextOf(parsed.steps());
        Message message = new Message(Role.ASSISTANT, content, null,
                toolCalls.isEmpty() ? null : List.copyOf(toolCalls), null, null, null);
        return new Response(message, toUsage(parsed.usage()), finishReason(status, toolCalls));
    }

    /**
     * 结束原因（统一口径：OpenAI/Anthropic 那套小写值）。
     *
     * <p>{@code completed} + 有工具调用 → {@code tool_calls}（驱动层据此执行工具）；
     * {@code incomplete} → {@code length}（输出被截断；驱动层对残缺的工具参数 fail-closed）；
     * 其余状态原样透出（不猜：{@code in_progress} / {@code queued} / {@code budget_exceeded} …）。
     */
    private static String finishReason(String status, List<ToolCall> toolCalls) {
        boolean hasCalls = !toolCalls.isEmpty();
        if (status == null) {
            return hasCalls ? Response.FINISH_TOOL_CALLS : null;
        }
        return switch (status) {
            case "completed" -> hasCalls ? Response.FINISH_TOOL_CALLS : "stop";
            case "incomplete" -> Response.FINISH_LENGTH;
            case "requires_action" -> hasCalls ? Response.FINISH_TOOL_CALLS : "requires_action";
            default -> status;
        };
    }

    /**
     * 输出文本：取**末尾连续**的 {@code model_output} 步骤里的文本。
     *
     * <p>与官方 SDK 的 {@code output_text} 辅助属性同口径——多步交互（先工具调用再回答）时，
     * 前面几轮的模型输出不该混进这一轮的回答里。
     */
    private static String outputTextOf(List<GeminiInteractionsDtos.Step> steps) {
        if (steps == null || steps.isEmpty()) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        for (int i = steps.size() - 1; i >= 0; i--) {
            GeminiInteractionsDtos.Step step = steps.get(i);
            if (step == null || !"model_output".equals(step.type())) {
                break;
            }
            if (step.content() == null) {
                continue;
            }
            for (int j = step.content().size() - 1; j >= 0; j--) {
                GeminiInteractionsDtos.Content content = step.content().get(j);
                if (content != null && "text".equals(content.type()) && content.text() != null) {
                    text.insert(0, content.text());
                }
            }
        }
        return text.toString();
    }

    /** {@code function_call} 步骤 → 工具调用列表。 */
    private static List<ToolCall> toolCallsOf(List<GeminiInteractionsDtos.Step> steps) {
        if (steps == null || steps.isEmpty()) {
            return List.of();
        }
        List<ToolCall> calls = new ArrayList<>();
        for (GeminiInteractionsDtos.Step step : steps) {
            if (step == null || !"function_call".equals(step.type())) {
                continue;
            }
            calls.add(new ToolCall(step.id() == null ? "" : step.id(),
                    step.name() == null ? "" : step.name(), argumentsJson(step.arguments())));
        }
        return calls;
    }

    /** 工具参数：对象 → JSON 文本（空参数 = {@code {}}）。 */
    private static String argumentsJson(Map<String, Object> arguments) {
        if (arguments == null || arguments.isEmpty()) {
            return "{}";
        }
        try {
            return new ObjectMapper().writeValueAsString(arguments);
        } catch (JacksonException e) {
            throw new IllegalStateException("gemini: 序列化工具参数失败", e);
        }
    }

    /**
     * 用量直读（Interactions 口径：输入含缓存读，{@code freshInput = 输入 - 缓存读}）。
     */
    static Usage toUsage(GeminiInteractionsDtos.Usage usage) {
        if (usage == null) {
            return new Usage(0, 0, 0, 0, null);
        }
        int input = value(usage.totalInputTokens());
        int output = value(usage.totalOutputTokens());
        int total = usage.totalTokens() == null ? input + output : value(usage.totalTokens());
        int cached = value(usage.totalCachedTokens());
        int thoughts = value(usage.totalThoughtTokens());
        UsageDetails details = new UsageDetails(
                new InputTokenDetails(cached, 0, 0),
                new OutputTokenDetails(thoughts, 0));
        return new Usage(input, Math.max(0, input - cached), output, total, details);
    }

    private static int value(Integer number) {
        return number == null ? 0 : number;
    }

    /** 错误条目 → 文本。 */
    private static String errorText(List<GeminiInteractionsDtos.ErrorInfo> errors) {
        if (errors == null || errors.isEmpty()) {
            return "未知错误";
        }
        StringBuilder text = new StringBuilder();
        for (GeminiInteractionsDtos.ErrorInfo error : errors) {
            if (error == null || error.message() == null || error.message().isBlank()) {
                continue;
            }
            if (text.length() > 0) {
                text.append("; ");
            }
            text.append(error.message());
        }
        return text.length() == 0 ? "未知错误" : text.toString();
    }

    /** 单条错误 → 文本。 */
    private static String errorText(GeminiInteractionsDtos.ErrorInfo error) {
        if (error == null || error.message() == null || error.message().isBlank()) {
            return "未知错误";
        }
        return error.message();
    }

    private String parseErrorBody(String body) {
        if (body == null || body.isBlank()) {
            return "未知错误";
        }
        try {
            JsonNode node = mapper.readTree(body);
            JsonNode error = node.get("error");
            if (error != null) {
                JsonNode message = error.get("message");
                if (message != null && !message.asString().isBlank()) {
                    return message.asString();
                }
            }
        } catch (JacksonException ignored) {
            // 解析失败退回原文摘要（错误信息必须可见）
        }
        String trimmed = body.strip();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) + "…" : trimmed;
    }

    /**
     * 事件类型兜底：JSON 里没有 {@code event_type} 时用 SSE 的 {@code event:} 字段。
     *
     * <p>两种线格式都见过（有的部署只发 {@code data:}，有的同时发 {@code event:}），
     * 只认一种就会把整条流读成「没有事件」。
     */
    private static GeminiInteractionsDtos.StreamEvent withEventTypeFallback(
            GeminiInteractionsDtos.StreamEvent parsed, String sseEvent) {
        if (parsed == null || parsed.eventType() != null
                || sseEvent == null || sseEvent.isBlank()) {
            return parsed;
        }
        return new GeminiInteractionsDtos.StreamEvent(sseEvent, parsed.index(), parsed.delta(),
                parsed.step(), parsed.interaction(), parsed.interactionId(), parsed.status(),
                parsed.usage(), parsed.error());
    }

    // -------------------------------------------------------------- 请求构造

    private GeminiInteractionsDtos.InteractionRequest buildRequest(Request request, boolean stream) {
        List<GeminiInteractionsDtos.Step> input = new ArrayList<>();
        StringBuilder system = new StringBuilder();
        List<Message> messages = request.messages() == null ? List.of() : request.messages();
        for (Message message : messages) {
            if (message.role() == Role.SYSTEM) {
                if (system.length() > 0) {
                    system.append("\n\n");
                }
                system.append(message.content() == null ? "" : message.content());
                continue;
            }
            input.addAll(stepsOf(message));
        }
        List<GeminiInteractionsDtos.ToolDeclaration> tools = null;
        if (request.tools() != null && !request.tools().isEmpty()) {
            List<GeminiInteractionsDtos.ToolDeclaration> declarations = new ArrayList<>();
            for (Tool tool : request.tools()) {
                declarations.add(new GeminiInteractionsDtos.ToolDeclaration(TOOL_TYPE_FUNCTION,
                        tool.name(), tool.description(), tool.parameters()));
            }
            tools = declarations;
        }
        return new GeminiInteractionsDtos.InteractionRequest(
                config.model(),
                input,
                system.length() == 0 ? null : system.toString(),
                tools,
                responseFormatOf(request),
                generationConfigOf(request),
                stream ? Boolean.TRUE : null);
    }

    /**
     * 消息 → 交互步骤。
     *
     * <p>Interactions 的历史是「步骤数组」，不是角色数组：
     * 用户消息 → {@code user_input}，助手文本 → {@code model_output}，
     * 助手工具调用 → {@code function_call}，工具回执 → {@code function_result}。
     */
    private List<GeminiInteractionsDtos.Step> stepsOf(Message message) {
        List<GeminiInteractionsDtos.Step> steps = new ArrayList<>();
        switch (message.role()) {
            case USER -> steps.add(new GeminiInteractionsDtos.Step("user_input",
                    contentsOf(message), null, null, null, null, null, null, null));
            case ASSISTANT -> {
                String text = message.content() == null ? "" : message.content();
                if (!text.isEmpty()) {
                    steps.add(new GeminiInteractionsDtos.Step("model_output",
                            List.of(new GeminiInteractionsDtos.Content("text", text, null, null, null)),
                            null, null, null, null, null, null, null));
                }
                if (message.toolCalls() != null) {
                    for (ToolCall call : message.toolCalls()) {
                        steps.add(new GeminiInteractionsDtos.Step("function_call", null,
                                call.id(), call.name(), argumentsOf(call), null, null, null, null));
                    }
                }
            }
            case TOOL -> steps.add(new GeminiInteractionsDtos.Step("function_result", null,
                    null, message.name(), null, message.toolCallId(), message.content(), null, null));
            case SYSTEM -> {
                // 系统提示走顶层 system_instruction（构造请求时已单独处理）
            }
        }
        return steps;
    }

    /**
     * 助手历史里的工具调用 → {@code arguments} 对象。
     *
     * <p>参数文本解析失败时报错：把坏参数当空对象发出去，模型会拿着空参数去调工具——
     * 报错比「静默发空参数」好查得多。
     */
    private Map<String, Object> argumentsOf(ToolCall call) {
        String args = call.args();
        if (args == null || args.isBlank()) {
            return Map.of();
        }
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> parsed = mapper.readValue(args, Map.class);
            return parsed;
        } catch (JacksonException e) {
            throw new IllegalArgumentException("gemini: 工具调用参数不是合法 JSON: " + call.id());
        }
    }

    /** 消息 → 内容块（多模态优先）。 */
    private List<GeminiInteractionsDtos.Content> contentsOf(Message message) {
        List<GeminiInteractionsDtos.Content> contents = new ArrayList<>();
        List<ContentPart> parts = message.contentParts();
        if (parts != null && !parts.isEmpty()) {
            for (ContentPart part : parts) {
                contents.add(contentOf(part));
            }
            return contents;
        }
        contents.add(new GeminiInteractionsDtos.Content("text",
                message.content() == null ? "" : message.content(), null, null, null));
        return contents;
    }

    /**
     * 内容块 → Interactions 内容块。
     *
     * <p>类型对照：{@code image} → {@code image}、{@code audio} → {@code audio}、
     * {@code file} → {@code document}（Interactions 没有 {@code file} 这一类）。
     * 未知类型**报错**——把未知块当文本发出去，模型看到的请求与宿主想的不一样。
     */
    private static GeminiInteractionsDtos.Content contentOf(ContentPart part) {
        String type = part.type() == null ? "" : part.type();
        return switch (type) {
            case "text" -> new GeminiInteractionsDtos.Content("text",
                    part.text() == null ? "" : part.text(), null, null, null);
            case "image" -> mediaContent("image", part);
            case "audio" -> mediaContent("audio", part);
            case "file" -> mediaContent("document", part);
            default -> throw new IllegalArgumentException("gemini: 不支持的内容块类型: " + part.type());
        };
    }

    /** 媒体内容块：有远程地址走 {@code uri}，否则走 {@code data}（base64）。 */
    private static GeminiInteractionsDtos.Content mediaContent(String type, ContentPart part) {
        if (part.url() != null && !part.url().isEmpty()) {
            return new GeminiInteractionsDtos.Content(type, null, null, part.mimeType(), part.url());
        }
        return new GeminiInteractionsDtos.Content(type, null,
                part.data() == null ? "" : part.data(), mimeOr(part.mimeType(), type), null);
    }

    /** MIME 缺省：图片补 {@code image/png}；其余不补（不凭空造类型）。 */
    private static String mimeOr(String mimeType, String type) {
        if (mimeType != null && !mimeType.isEmpty()) {
            return mimeType;
        }
        return "image".equals(type) ? "image/png" : null;
    }

    /**
     * 结构化输出：Interactions 的 {@code response_format} 是**顶层参数**（不是 generation_config 里的一项）。
     */
    private static GeminiInteractionsDtos.ResponseFormat responseFormatOf(Request request) {
        Request.ResponseFormat format = request.responseFormat();
        if (format == null) {
            return null;
        }
        if ("json_schema".equals(format.type())) {
            return new GeminiInteractionsDtos.ResponseFormat(RESPONSE_FORMAT_TEXT, JSON_MIME_TYPE,
                    format.schema());
        }
        if ("json_object".equals(format.type())) {
            return new GeminiInteractionsDtos.ResponseFormat(RESPONSE_FORMAT_TEXT, JSON_MIME_TYPE, null);
        }
        return null;
    }

    /**
     * 生成配置：输出上限 + 采样温度 + 思考档位。
     *
     * <p>{@code reasoningEffort}（low/medium/high）映射到 Interactions 的
     * {@code generation_config.thinking_level}——那是新协议里思考投入的落点。
     *
     * <p>全空时**整个键不出现**：Interactions 的 {@code generation_config} 是可选参数，
     * 发一个空对象等于告诉服务端「按默认来」——虽然等价，但多一个键就多一处可能漂移的地方。
     */
    private static GeminiInteractionsDtos.GenerationConfig generationConfigOf(Request request) {
        Integer maxTokens = request.maxTokens();
        Double temperature = request.temperature();
        String thinkingLevel = request.reasoningEffort();
        if (maxTokens == null && temperature == null && thinkingLevel == null) {
            return null;
        }
        return new GeminiInteractionsDtos.GenerationConfig(maxTokens, temperature, thinkingLevel);
    }

    // ------------------------------------------------------------ 流式聚合器

    /** 流式聚合器：文本/推理增量、工具调用、用量、结束状态。 */
    private final class Accumulator {

        private final StringBuilder content = new StringBuilder();
        private final StringBuilder reasoning = new StringBuilder();
        /** 按步骤索引记着「正在拼参数的函数调用」。 */
        private final Map<Integer, PendingCall> pending = new LinkedHashMap<>();
        private final List<ToolCall> toolCalls = new ArrayList<>();
        private GeminiInteractionsDtos.Usage usage;
        private String status;
        /** 终止事件里带回的最终步骤（有则更权威）。 */
        private List<GeminiInteractionsDtos.Step> finalSteps;
        private StreamChunk lastEmitted;

        void accept(GeminiInteractionsDtos.StreamEvent event) {
            // 每个事件至多产生一个发射块；无内容的块不能把上一个块再发一遍
            lastEmitted = null;
            String type = event.eventType();
            if (type == null) {
                return;
            }
            switch (type) {
                case "step.start" -> {
                    GeminiInteractionsDtos.Step step = event.step();
                    if (step != null && "function_call".equals(step.type())) {
                        pending.put(indexOf(event), new PendingCall(step.id(), step.name(),
                                step.arguments()));
                    }
                }
                case "step.delta" -> acceptDelta(event);
                case "step.stop" -> {
                    PendingCall call = pending.remove(indexOf(event));
                    if (call != null) {
                        ToolCall built = call.toToolCall();
                        toolCalls.add(built);
                        lastEmitted = new StreamChunk(null, null, built, null);
                    }
                }
                case GeminiInteractionsStreamRules.EVENT_COMPLETED,
                        GeminiInteractionsStreamRules.EVENT_CANCELLED -> {
                    status = event.status() != null ? event.status()
                            : (event.interaction() == null ? null : event.interaction().status());
                    if (event.usage() != null) {
                        usage = event.usage();
                    } else if (event.interaction() != null && event.interaction().usage() != null) {
                        usage = event.interaction().usage();
                    }
                    if (event.interaction() != null && event.interaction().steps() != null) {
                        finalSteps = event.interaction().steps();
                    }
                }
                default -> {
                    // interaction.created / interaction.status_update 等：只关心状态与用量
                    if (event.usage() != null) {
                        usage = event.usage();
                    }
                    if (event.status() != null) {
                        status = event.status();
                    }
                }
            }
        }

        /** 增量分派：文本 / 思考摘要 / 函数参数片段。 */
        private void acceptDelta(GeminiInteractionsDtos.StreamEvent event) {
            GeminiInteractionsDtos.Delta delta = event.delta();
            if (delta == null || delta.type() == null) {
                return;
            }
            switch (delta.type()) {
                case "text" -> {
                    if (delta.text() != null && !delta.text().isEmpty()) {
                        content.append(delta.text());
                        lastEmitted = new StreamChunk(delta.text(), null, null, null);
                    }
                }
                case "thought_summary" -> {
                    String text = delta.text() != null ? delta.text()
                            : (delta.content() == null ? null : delta.content().text());
                    if (text != null && !text.isEmpty()) {
                        reasoning.append(text);
                        lastEmitted = new StreamChunk(null, text, null, null);
                    }
                }
                case "arguments_delta" -> {
                    PendingCall call = pending.get(indexOf(event));
                    if (call != null && delta.arguments() != null) {
                        call.arguments.append(delta.arguments());
                    }
                }
                default -> {
                    // 音视频增量等：Interactions 里不进统一文本模型，忽略
                }
            }
        }

        /** 步骤索引（缺省用 -1：只有一个在拼的调用时不至于串号）。 */
        private int indexOf(GeminiInteractionsDtos.StreamEvent event) {
            return event.index() == null ? -1 : event.index();
        }

        /** 流结束后产出统一四元组（聚合态直接组装，不走单块归一路径）。 */
        Response toResponse() {
            String text = content.toString();
            List<ToolCall> calls = new ArrayList<>(toolCalls);
            if (finalSteps != null) {
                if (text.isEmpty()) {
                    text = outputTextOf(finalSteps);
                }
                List<ToolCall> authoritative = toolCallsOf(finalSteps);
                if (!authoritative.isEmpty()) {
                    calls = authoritative;
                }
            }
            Message message = new Message(Role.ASSISTANT, text, null,
                    calls.isEmpty() ? null : List.copyOf(calls), null, null,
                    reasoning.length() == 0 ? null : reasoning.toString());
            Usage aggregated = usage == null ? new Usage(0, 0, 0, 0, null) : toUsage(usage);
            return new Response(message, aggregated, finishReason(status, calls));
        }
    }

    /** 正在拼参数的函数调用（参数分片到达，攒齐了才算一次调用）。 */
    private static final class PendingCall {

        private final String id;
        private final String name;
        private final StringBuilder arguments = new StringBuilder();

        PendingCall(String id, String name, Map<String, Object> arguments) {
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
            if (arguments != null && !arguments.isEmpty()) {
                this.arguments.append(argumentsJson(arguments));
            }
        }

        ToolCall toToolCall() {
            String text = arguments.toString();
            return new ToolCall(id, name, text.isEmpty() ? "{}" : text);
        }
    }
}
