package net.hegq.mos4j.model.protocol.gemini.generatecontent;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.chat.Capability;
import net.hegq.mos4j.model.chat.ChatModel;
import net.hegq.mos4j.model.chat.Request;
import net.hegq.mos4j.model.chat.Response;
import net.hegq.mos4j.model.StatusError;
import net.hegq.mos4j.model.chat.StreamAbortedException;
import net.hegq.mos4j.model.chat.StreamChunk;
import net.hegq.mos4j.model.chat.StreamEmitter;
import net.hegq.mos4j.model.chat.StreamTruncatedException;
import net.hegq.mos4j.model.chat.ContentPart;
import net.hegq.mos4j.model.InputTokenDetails;
import net.hegq.mos4j.model.chat.Message;
import net.hegq.mos4j.model.OutputTokenDetails;
import net.hegq.mos4j.model.chat.Role;
import net.hegq.mos4j.model.chat.ToolCall;
import net.hegq.mos4j.model.Usage;
import net.hegq.mos4j.model.UsageDetails;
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
 * Gemini GenerateContent 协议适配器（T6.3，**旧方言**）。
 *
 * <p><b>为什么它留在子包里</b>：Google 的对话主线已经换成 Interactions
 * （{@link net.hegq.mos4j.model.protocol.gemini.GeminiInteractionsModel}，放在 Gemini 根包）。
 * GenerateContent 仍然被大量网关与存量宿主使用，所以实现保留、行为一字不改，
 * 只是落点从 Gemini 根包下沉到 {@code protocol.gemini.generatecontent}——
 * 包名即方言，两个方言不会互相混淆。
 *
 * <p><b>关键语义（不得擅改）</b>：</p>
 * <ul>
 *   <li><b>结束判定（M5）</b>：{@code finishReason} 是结束标记——语义比 OpenAI/Anthropic
 *       更严（有 finishReason 即完整；缺省 {@code require_finish=true} 时无 finishReason
 *       即使流正常读完也按截断报错）。{@code require_finish} 开关可关：
 *       关掉后流读完即完整（g5b 语料），适配「上游网关丢 finishReason」的现实。</li>
 *   <li><b>只取 candidates[0]</b>，多候选边界场景丢弃其余（G6）。</li>
 *   <li><b>functionCall.args 已是完整 JSON 对象</b>：直接序列化成字符串放进
 *       {@link ToolCall#args()}（不拼分片）。</li>
 *   <li><b>usage 直读</b>：prompt/completion/total 直接映射，details 放缓存读。</li>
 * </ul>
 */
public final class GeminiGenerateContentModel implements ChatModel {

    /** 提供方标识（错误文本前缀）。 */
    public static final String PROVIDER = "gemini-generatecontent";

    /** 缺省开关值：流结束必须有 finishReason（比 OpenAI/Anthropic 严）。 */
    public static final boolean DEFAULT_REQUIRE_FINISH = true;

    /** 结构化输出下发的 MIME 类型（Gemini 侧的开关就是它，对齐 Go {@code ResponseMIMEType}）。 */
    private static final String JSON_MIME_TYPE = "application/json";

    private final GeminiGenerateContentConfig config;
    private final HttpTransport transport;
    private final ObjectMapper mapper;
    private final boolean requireFinish;

    public GeminiGenerateContentModel(GeminiGenerateContentConfig config) {
        this(config, DEFAULT_REQUIRE_FINISH);
    }

    public GeminiGenerateContentModel(GeminiGenerateContentConfig config, boolean requireFinish) {
        this(config, requireFinish, new HttpTransport(config == null ? null : config.normalized().timeout()));
    }

    public GeminiGenerateContentModel(GeminiGenerateContentConfig config, boolean requireFinish, HttpTransport transport) {
        this.config = config.normalized();
        this.transport = transport;
        this.requireFinish = requireFinish;
        this.mapper = new ObjectMapper();
    }

    @Override
    public Set<Capability> capabilities() {
        return Set.of(Capability.FUNCTION_CALLING, Capability.STREAMING,
                Capability.STRUCTURED_OUTPUT, Capability.MULTIMODAL);
    }

    /** 提供方 id（Describe 快照报它：协议名，不是类名）。 */
    @Override
    public String provider() {
        return PROVIDER;
    }

    /**
     * 是否要求结束原因（{@code finishReason}）。
     *
     * <p>逃生阀本身要看得见：宿主以为自己开了还是关了，得能问出来。
     *
     * @return {@code true} = 缺省要求结束原因（缺 {@code finishReason} 即按截断处理）
     */
    public boolean requireFinish() {
        return requireFinish;
    }

    // ---------------------------------------------------------------- 非流式

    @Override
    public Response chat(Request request) {
        return chat(request, CancellationToken.none());
    }

    @Override
    public Response chat(Request request, CancellationToken cancellation) {
        try {
            String body = mapper.writeValueAsString(buildRequest(request));
            HttpTransport.HttpResponseBody raw =
                    transport.send(config.generateUrl(), body, config.headers(), false, cancellation);
            GeminiGenerateContentDtos.GenerateContentResponse parsed;
            try (InputStream in = raw.body()) {
                parsed = mapper.readValue(in, GeminiGenerateContentDtos.GenerateContentResponse.class);
            }
            return toResponse(parsed);
        } catch (HttpTransport.TransportStatusException e) {
            throw new StatusError(PROVIDER, e.statusCode(), parseErrorBody(e.body()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("gemini-generatecontent: 请求被中断");
        } catch (IOException e) {
            throw new UncheckedIOException("gemini-generatecontent: 请求失败", e);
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
        StreamTermination<GeminiGenerateContentDtos.GenerateContentResponse> term =
                GeminiGenerateContentStreamRules.termination(requireFinish);
        try {
            String body = mapper.writeValueAsString(buildRequest(request));
            HttpTransport.HttpResponseBody raw =
                    transport.send(config.streamUrl(), body, config.headers(), true, cancellation);
            try (InputStream in = raw.body()) {
                SseEventReader.read(in, event -> {
                    cancellation.throwIfCancelled();
                    if (event.data() == null || event.data().isBlank()) {
                        // Gemini 无终止哨兵（不发 [DONE]）：空 data 行跳过，读到 EOF 为止
                        return true;
                    }
                    GeminiGenerateContentDtos.GenerateContentResponse chunk =
                            mapper.readValue(event.data(), GeminiGenerateContentDtos.GenerateContentResponse.class);
                    // 记下「已见到结束原因」但不停止：usageMetadata 常在
                    // finishReason 之后的 data 行里到达（g1 语料即如此）
                    term.observe(chunk);
                    acc.accept(chunk);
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
            throw new java.util.concurrent.CancellationException("gemini-generatecontent: 流式请求被中断");
        } catch (IOException e) {
            throw new UncheckedIOException("gemini-generatecontent: 流式请求失败", e);
        }

        // M5（Gemini 侧）：finishReason 即结束标记，比 OpenAI/Anthropic 更严——
        // require_finish=true（缺省）时流读完仍无 finishReason = 截断（g5a）；
        // 开关关掉后流读完即完整（g5b，容忍上游网关丢 finishReason）。
        // 判据在 GeminiGenerateContentStreamRules（wire 层消费方共用同一份）。
        if (term.streamIncomplete()) {
            throw new StreamTruncatedException();
        }
        return acc.toResponse();
    }

    // -------------------------------------------------------------- 响应归一

    /** 协议响应 → 统一四元组。 */
    private Response toResponse(GeminiGenerateContentDtos.GenerateContentResponse parsed) {
        String content = "";
        List<ToolCall> toolCalls = null;
        String finishReason = null;
        if (parsed.candidates() != null && !parsed.candidates().isEmpty()) {
            GeminiGenerateContentDtos.Candidate candidate = parsed.candidates().get(0);
            finishReason = candidate.finishReason();
            if (candidate.content() != null && candidate.content().parts() != null) {
                StringBuilder text = new StringBuilder();
                List<ToolCall> calls = new ArrayList<>();
                for (GeminiGenerateContentDtos.Part part : candidate.content().parts()) {
                    if (part.text() != null) {
                        text.append(part.text());
                    } else if (part.functionCall() != null) {
                        GeminiGenerateContentDtos.FunctionCall call = part.functionCall();
                        String args;
                        try {
                            args = call.args() == null ? "{}" : mapper.writeValueAsString(call.args());
                        } catch (JacksonException e) {
                            throw new IllegalStateException("gemini-generatecontent: 序列化工具参数失败", e);
                        }
                        calls.add(new ToolCall(call.id() == null ? "" : call.id(),
                                call.name() == null ? "" : call.name(), args));
                    }
                    // 未知 part 类型忽略
                }
                content = text.toString();
                if (!calls.isEmpty()) {
                    toolCalls = calls;
                }
            }
        } else if (parsed.promptFeedback() != null && parsed.promptFeedback().blockReason() != null) {
            throw new StatusError(PROVIDER, 0, "请求被拦截: " + parsed.promptFeedback().blockReason());
        }
        Message message = new Message(Role.ASSISTANT, content, null, toolCalls,
                null, null, null);
        return new Response(message, toUsage(parsed.usageMetadata()), finishReason);
    }

    /** 用量直读（Gemini 口径：prompt 含缓存读，freshInput = prompt - cached）。 */
    static Usage toUsage(GeminiGenerateContentDtos.UsageMetadata dto) {
        if (dto == null) {
            return new Usage(0, 0, 0, 0, null);
        }
        int prompt = dto.promptTokenCount() == null ? 0 : dto.promptTokenCount();
        int completion = dto.candidatesTokenCount() == null ? 0 : dto.candidatesTokenCount();
        int total = dto.totalTokenCount() == null ? (prompt + completion) : dto.totalTokenCount();
        int cached = dto.cachedContentTokenCount() == null ? 0 : dto.cachedContentTokenCount();
        int thoughts = dto.thoughtsTokenCount() == null ? 0 : dto.thoughtsTokenCount();
        UsageDetails details = new UsageDetails(
                new InputTokenDetails(cached, 0, 0),
                new OutputTokenDetails(thoughts > 0 ? thoughts : 0, 0));
        return new Usage(prompt, Math.max(0, prompt - cached), completion, total, details);
    }

    private String parseErrorBody(String body) {
        if (body == null || body.isBlank()) {
            return "未知错误";
        }
        try {
            GeminiGenerateContentDtos.GenerateContentResponse parsed =
                    mapper.readValue(body, GeminiGenerateContentDtos.GenerateContentResponse.class);
            if (parsed.promptFeedback() != null && parsed.promptFeedback().blockReason() != null) {
                return "请求被拦截: " + parsed.promptFeedback().blockReason();
            }
        } catch (JacksonException ignored) {
            // 解析失败退回原文摘要（错误信息必须可见）
        }
        String trimmed = body.strip();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) + "…" : trimmed;
    }

    // -------------------------------------------------------------- 请求构造

    private GeminiGenerateContentDtos.GenerateContentRequest buildRequest(Request request) {
        List<GeminiGenerateContentDtos.Content> contents = new ArrayList<>();
        GeminiGenerateContentDtos.Content system = null;
        for (Message message : request.messages()) {
            if (message.role() == Role.SYSTEM) {
                system = new GeminiGenerateContentDtos.Content("user",
                        List.of(GeminiGenerateContentDtos.Part.ofText(message.content() == null ? "" : message.content())));
                continue;
            }
            String role = message.role() == Role.ASSISTANT ? "model" : "user";
            contents.add(new GeminiGenerateContentDtos.Content(role, partsOf(message)));
        }
        List<GeminiGenerateContentDtos.ToolDeclaration> tools = null;
        if (request.tools() != null && !request.tools().isEmpty()) {
            List<GeminiGenerateContentDtos.FunctionDeclaration> decls = new ArrayList<>();
            for (var tool : request.tools()) {
                decls.add(new GeminiGenerateContentDtos.FunctionDeclaration(tool.name(), tool.description(),
                        tool.parameters()));
            }
            tools = List.of(new GeminiGenerateContentDtos.ToolDeclaration(decls));
        }
        GeminiGenerateContentDtos.GenerationConfig generationConfig = generationConfigOf(request);
        return new GeminiGenerateContentDtos.GenerateContentRequest(contents, system, tools, generationConfig);
    }

    /**
     * 生成配置：采样参数 + 结构化输出。
     *
     * <p><b>结构化输出的 Gemini 形状</b>（对齐 Go {@code buildRequest}）：
     * {@code json_schema} → {@code responseMimeType=application/json} +
     * {@code responseSchema}；{@code json_object} → 只发 MIME 类型。
     * <b>{@code name} 在 Gemini 侧没有落点</b>（协议字段里没有名字位）——
     * 不是丢了，是 Go 也没发。
     */
    private GeminiGenerateContentDtos.GenerationConfig generationConfigOf(Request request) {
        Request.ResponseFormat format = request.responseFormat();
        if (format == null) {
            return new GeminiGenerateContentDtos.GenerationConfig(request.temperature(), request.maxTokens());
        }
        String mimeType = null;
        Map<String, Object> schema = null;
        if ("json_schema".equals(format.type())) {
            mimeType = JSON_MIME_TYPE;
            schema = format.schema();
        } else if ("json_object".equals(format.type())) {
            mimeType = JSON_MIME_TYPE;
        }
        return new GeminiGenerateContentDtos.GenerationConfig(
                request.temperature(), request.maxTokens(), mimeType, schema);
    }

    /**
     * 消息 → parts（文本 / 图片 / 音频 / 文件 / 工具回执 / 工具调用）。
     *
     * <p><b>媒体分派口径（对齐 Go {@code geminiParts}）</b>：
     * {@code image} / {@code audio} 有远程地址走 {@code fileData}（MIME **原样**），否则走 {@code inlineData}（base64，MIME 缺省 {@code image/png}）；
     * {@code file} <b>只</b>走 {@code fileData}（Gemini 侧的 file 就是 URI 形状）。
     * 未知类型直接报错，<b>不静默丢弃</b>——静默丢丢的是宿主的意图，比报错难查得多。</p>
     */
    private List<GeminiGenerateContentDtos.Part> partsOf(Message message) {
        List<GeminiGenerateContentDtos.Part> parts = new ArrayList<>();
        List<ContentPart> contentParts = message.contentParts();
        if (contentParts != null && !contentParts.isEmpty()) {
            for (ContentPart part : contentParts) {
                String type = part.type() == null ? "" : part.type();
                switch (type) {
                    case "text" -> parts.add(GeminiGenerateContentDtos.Part.ofText(part.text() == null ? "" : part.text()));
                    case "image", "audio" -> {
                        if (part.url() != null && !part.url().isEmpty()) {
                            // fileData 分支用**原样** MIME（Go: MIMEType: p.MIME）
                            parts.add(GeminiGenerateContentDtos.Part.ofFileData(
                                    part.mimeType() == null ? "" : part.mimeType(), part.url()));
                        } else {
                            // inlineData 分支才补缺省 MIME（Go: mimeOr(p.MIME, "image/png")）
                            parts.add(GeminiGenerateContentDtos.Part.ofImage(
                                    mimeOr(part.mimeType()), part.data() == null ? "" : part.data()));
                        }
                    }
                    case "file" -> parts.add(GeminiGenerateContentDtos.Part.ofFileData(
                            part.mimeType() == null ? "" : part.mimeType(),
                            part.url() == null ? "" : part.url()));
                    default -> throw new IllegalArgumentException("gemini-generatecontent: 不支持的内容块类型: " + part.type());
                }
            }
        }
        // 工具回执：functionResponse part（response 是对象；文本结果包在 result 里）
        if (message.toolCallId() != null && !message.toolCallId().isEmpty()) {
            String name = message.toolCallId();
            parts.add(GeminiGenerateContentDtos.Part.ofFunctionResponse(name,
                    Map.of("result", message.content() == null ? "" : message.content())));
        }
        // assistant 的工具调用：functionCall part（args 反序列化回对象）
        if (message.toolCalls() != null && !message.toolCalls().isEmpty()) {
            for (ToolCall call : message.toolCalls()) {
                Map<String, Object> args;
                try {
                    args = call.args() == null || call.args().isEmpty()
                            ? Map.of() : mapper.readValue(call.args(), Map.class);
                } catch (JacksonException e) {
                    throw new IllegalArgumentException("gemini-generatecontent: 工具调用参数不是合法 JSON: " + call.id());
                }
                parts.add(GeminiGenerateContentDtos.Part.ofFunctionCall(
                        new GeminiGenerateContentDtos.FunctionCall(call.id(), call.name(), args)));
            }
        }
        if (parts.isEmpty() && message.content() != null && !message.content().isEmpty()) {
            parts.add(GeminiGenerateContentDtos.Part.ofText(message.content()));
        }
        return parts;
    }

    /** MIME 缺省 {@code image/png}（对齐 Go 的 {@code mimeOr(p.MIME, "image/png")}，**只用于 inlineData**）。 */
    private static String mimeOr(String mimeType) {
        return mimeType == null || mimeType.isEmpty() ? "image/png" : mimeType;
    }

    // ------------------------------------------------------------ 流式聚合器
    /** 流式聚合器：parts 拼接、finishReason、usage 直读。 */
    private final class Accumulator {

        private final StringBuilder content = new StringBuilder();
        private final List<ToolCall> toolCalls = new ArrayList<>();
        private final Map<String, ToolCall> toolCallsById = new LinkedHashMap<>();
        private Integer prompt;
        private Integer completion;
        private Integer total;
        private Integer cached;
        private Integer thoughts;
        private String finishReason;
        private StreamChunk lastEmitted;

        void accept(GeminiGenerateContentDtos.GenerateContentResponse chunk) {
            // 每个只产生至多一个发射块；无内容/usage-only 的 chunk 不能把上一个块再发一遍
            lastEmitted = null;
            if (chunk.candidates() != null && !chunk.candidates().isEmpty()) {
                GeminiGenerateContentDtos.Candidate candidate = chunk.candidates().get(0);
                if (candidate.finishReason() != null && !candidate.finishReason().isEmpty()) {
                    finishReason = candidate.finishReason();
                }
                if (candidate.content() != null && candidate.content().parts() != null) {
                    StringBuilder text = new StringBuilder();
                    for (GeminiGenerateContentDtos.Part part : candidate.content().parts()) {
                        if (part.text() != null) {
                            content.append(part.text());
                            text.append(part.text());
                        } else if (part.functionCall() != null) {
                            GeminiGenerateContentDtos.FunctionCall call = part.functionCall();
                            String args;
                            try {
                                args = call.args() == null ? "{}"
                                        : mapper.writeValueAsString(call.args());
                            } catch (JacksonException e) {
                                throw new IllegalStateException("gemini-generatecontent: 序列化工具参数失败", e);
                            }
                            // 同 id 的 functionCall 跨 chunk 重复（g2 语料：先 {} 再全量）——
                            // 按 id 合并，后到的 args 覆盖（最后一块是最终完整对象）
                            ToolCall incoming = new ToolCall(call.id() == null ? "" : call.id(),
                                    call.name() == null ? "" : call.name(), args);
                            ToolCall existing = toolCallsById.get(incoming.id());
                            if (existing != null) {
                                toolCalls.set(toolCalls.indexOf(existing), incoming);
                            } else {
                                toolCalls.add(incoming);
                                toolCallsById.put(incoming.id(), incoming);
                            }
                        }
                    }
                    lastEmitted = text.isEmpty()
                            ? (finishReason == null ? null
                            : new StreamChunk(null, null, null, finishReason))
                            : new StreamChunk(text.toString(), null, null,
                            finishReason);
                }
            }
            if (chunk.usageMetadata() != null) {
                GeminiGenerateContentDtos.UsageMetadata usage = chunk.usageMetadata();
                // 直读：chunk 间覆盖（快照语义，last wins）
                if (usage.promptTokenCount() != null) {
                    prompt = usage.promptTokenCount();
                }
                if (usage.candidatesTokenCount() != null) {
                    completion = usage.candidatesTokenCount();
                }
                if (usage.totalTokenCount() != null) {
                    total = usage.totalTokenCount();
                }
                if (usage.cachedContentTokenCount() != null) {
                    cached = usage.cachedContentTokenCount();
                }
                if (usage.thoughtsTokenCount() != null) {
                    thoughts = usage.thoughtsTokenCount();
                }
            }
        }

        /** 流结束后产出统一四元组（聚合态直接组装，不走单块归一路径）。 */
        Response toResponse() {
            Message message = new Message(Role.ASSISTANT, content.toString(), null,
                    toolCalls.isEmpty() ? null : List.copyOf(toolCalls), null, null, null);
            GeminiGenerateContentDtos.UsageMetadata usage = usageSnapshot();
            boolean noUsage = usage.promptTokenCount() == null && usage.candidatesTokenCount() == null
                    && usage.totalTokenCount() == null;
            return new Response(message, noUsage ? new Usage(0, 0, 0, 0, null) : toUsage(usage),
                    finishReason);
        }

        /** 聚合的 usage（各字段 last wins 后组装）。 */
        GeminiGenerateContentDtos.UsageMetadata usageSnapshot() {
            return new GeminiGenerateContentDtos.UsageMetadata(prompt, completion, total, cached, thoughts);
        }
    }
}
