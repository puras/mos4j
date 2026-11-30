package net.hegq.mos4j.model.protocol.dashscope;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 百炼原生方言的异步任务线格式（DTO 只描述报文，不放逻辑）。
 *
 * <p><b>提交与查询同形</b>：提交回 {@code {"output":{"task_id":…,"task_status":"PENDING"}}}，
 * 查询回 {@code {"output":{"task_id":…,"task_status":"…","results":[…]}}}——
 * 所以一套 DTO 覆盖两个端点。
 */
final class DashScopeTaskDtos {

    private DashScopeTaskDtos() {
    }

    /** 提交请求体。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record TaskSubmitDto(
            @JsonProperty("model") String model,
            @JsonProperty("input") InputDto input,
            @JsonProperty("parameters") Map<String, Object> parameters) {
    }

    /** 输入段（提示词）。 */
    record InputDto(@JsonProperty("prompt") String prompt) {
    }

    /** 任务响应体（提交与查询共用）。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record TaskResponseDto(
            @JsonProperty("request_id") String requestId,
            @JsonProperty("output") OutputDto output,
            @JsonProperty("usage") Map<String, Object> usage,
            @JsonProperty("code") String code,
            @JsonProperty("message") String message) {
    }

    /** 输出段。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record OutputDto(
            @JsonProperty("task_id") String taskId,
            @JsonProperty("task_status") String taskStatus,
            @JsonProperty("results") List<ResultDto> results,
            @JsonProperty("task_metrics") Map<String, Object> taskMetrics) {
    }

    /**
     * 一条结果。
     *
     * <p><b>两种形状</b>：成功时给 {@code url}（产物地址），失败时给 {@code code} + {@code message}
     * （这一条子任务失败了，其它条可能还是好的）。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ResultDto(
            @JsonProperty("url") String url,
            @JsonProperty("code") String code,
            @JsonProperty("message") String message,
            @JsonProperty("orig_prompt") String origPrompt,
            @JsonProperty("actual_prompt") String actualPrompt) {
    }
}
