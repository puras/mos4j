package net.hegq.mos4j.model.protocol.gemini;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * Gemini Interactions 协议线格式 DTO。
 *
 * <p><b>形状取自官方 SDK</b>（{@code js-genai} / {@code python-genai} 的生成类型），
 * 不是从 GenerateContent 推的：Interactions 的线格式是 snake_case（GenerateContent 是 camelCase），
 * 响应是「类型化 {@code steps[]}」而不是 {@code candidates[]}。
 *
 * <p><b>为什么 DTO 用开放形状</b>：步骤类型有二十多种（{@code model_output} / {@code thought} /
 * {@code function_call} / {@code function_result} / {@code google_search_call} …），
 * 每种一套字段；全建模会变成几十个类，而 mos4j 只消费其中三类（文本输出、工具调用、工具回执）。
 * 未知字段一律忽略（{@code ignoreUnknown}），未知步骤类型跳过——服务端加新类型不会把客户端打挂。
 */
final class GeminiInteractionsDtos {

    private GeminiInteractionsDtos() {
    }

    // ------------------------------------------------------------------ 响应

    /** 交互资源（非流式响应 / 流式生命周期事件里的 interaction 片段）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Interaction(
            String id,
            String status,
            List<Step> steps,
            Usage usage,
            List<ErrorInfo> errors) {
    }

    /** 错误条目（{@code status=failed} 时带原因）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ErrorInfo(String code, String message, String status) {
    }

    /**
     * 步骤（开放形状：按 {@code type} 分派）。
     *
     * <p>{@code function_call} 用 {@code id}/{@code name}/{@code arguments}；
     * {@code function_result} 用 {@code call_id}/{@code name}/{@code result}；
     * {@code user_input}/{@code model_output} 用 {@code content}。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Step(
            String type,
            List<Content> content,
            String id,
            String name,
            Map<String, Object> arguments,
            @JsonProperty("call_id") String callId,
            Object result,
            @JsonProperty("is_error") Boolean isError,
            String signature) {
    }

    /** 内容块（按 {@code type} 分派：text / image / audio / document / video）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Content(
            String type,
            String text,
            String data,
            @JsonProperty("mime_type") String mimeType,
            String uri) {
    }

    /** 用量（Interactions 口径：snake_case；输入 token 含缓存命中）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Usage(
            @JsonProperty("total_input_tokens") Integer totalInputTokens,
            @JsonProperty("total_output_tokens") Integer totalOutputTokens,
            @JsonProperty("total_tokens") Integer totalTokens,
            @JsonProperty("total_cached_tokens") Integer totalCachedTokens,
            @JsonProperty("total_thought_tokens") Integer totalThoughtTokens,
            @JsonProperty("total_tool_use_tokens") Integer totalToolUseTokens) {
    }

    // ------------------------------------------------------------------ 流事件

    /**
     * 流事件（{@code event_type} 是分派键）。
     *
     * <p>事件类型：{@code interaction.created} / {@code interaction.status_update} /
     * {@code step.start} / {@code step.delta} / {@code step.stop} / {@code interaction.completed} /
     * {@code interaction.cancelled} / {@code error}。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record StreamEvent(
            @JsonProperty("event_type") String eventType,
            Integer index,
            Delta delta,
            Step step,
            Interaction interaction,
            @JsonProperty("interaction_id") String interactionId,
            String status,
            Usage usage,
            ErrorInfo error) {
    }

    /** 增量（按 {@code type} 分派：text / thought_summary / arguments_delta / image / audio …）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Delta(
            String type,
            String text,
            String arguments,
            Content content) {
    }

    // ------------------------------------------------------------------ 请求

    /**
     * 请求体。
     *
     * <p><b>为什么标 {@code NON_NULL}</b>：未设置的键整个不出现。「给了空值」与「没给」
     * 在协议上不等价（Go 侧每个字段都是 {@code omitempty}）。
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record InteractionRequest(
            String model,
            Object input,
            @JsonProperty("system_instruction") String systemInstruction,
            List<ToolDeclaration> tools,
            @JsonProperty("response_format") ResponseFormat responseFormat,
            @JsonProperty("generation_config") GenerationConfig generationConfig,
            Boolean stream) {
    }

    /** 工具声明（Interactions 用扁平形状：{@code type=function} + name/description/parameters）。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ToolDeclaration(
            String type,
            String name,
            String description,
            Map<String, Object> parameters) {
    }

    /** 结构化输出格式（**顶层参数**，不再塞进 generation_config）。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ResponseFormat(
            String type,
            @JsonProperty("mime_type") String mimeType,
            Map<String, Object> schema) {
    }

    /** 生成配置。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record GenerationConfig(
            @JsonProperty("max_output_tokens") Integer maxOutputTokens,
            Double temperature,
            @JsonProperty("thinking_level") String thinkingLevel) {
    }
}
