package net.hegq.mos4j.model.protocol.dashscope;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Artifact;
import net.hegq.mos4j.model.StatusError;
import net.hegq.mos4j.model.TaskHandle;
import net.hegq.mos4j.model.TaskStatus;
import net.hegq.mos4j.model.transport.HttpTransport;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 百炼原生方言的异步任务客户端（图像与视频共用一条任务协议）。
 *
 * <p><b>协议形状</b>（百炼公开文档）：
 * <pre>
 * 提交：POST {base}/services/aigc/{业务路径}   {"model":…,"input":{"prompt":…},"parameters":{…}}
 *       → {"output":{"task_id":"…","task_status":"PENDING"}}
 * 查询：GET  {base}/tasks/{task_id}
 *       → {"output":{"task_id":"…","task_status":"SUCCEEDED","results":[{"url":"…"}]}}
 * </pre>
 *
 * <p><b>状态取值与底座一一对应</b>：{@code PENDING / RUNNING / SUCCEEDED / FAILED / CANCELED / UNKNOWN}
 * ——不认识的取值落到 {@link TaskStatus#UNKNOWN}（不猜：猜成功会拿空产物当结果，
 * 猜失败会误杀仍在跑的任务）。
 *
 * <p><b>产物是远端地址，不是字节</b>：百炼回的是 URL（有效期 24 小时）。
 * 这里把字节取回来交成 {@link Artifact.InMemory}——<b>框架只产内存形态</b>，
 * 落盘是宿主的权限边界（{@link net.hegq.mos4j.model.ArtifactSink}）。
 * 代价是大视频会整块进内存——这是「框架不替宿主写盘」这条口径的直接结果，
 * 宿主嫌重就自己接一个 sink 提前落盘。
 */
public final class DashScopeTaskClient {

    /** 提供方 id（Describe / 日志报它，与注册表名字同源）。 */
    public static final String PROVIDER = "dashscope";

    private final DashScopeConnection connection;
    private final HttpTransport transport;
    private final ObjectMapper mapper;

    /**
     * @param connection 连接面（可空 = 全缺省）
     * @param transport  传输层（宿主可注入以复用连接池）
     */
    public DashScopeTaskClient(DashScopeConnection connection, HttpTransport transport) {
        this.connection = connection == null ? DashScopeConnection.of(null, null) : connection.normalized();
        this.transport = transport;
        this.mapper = new ObjectMapper();
    }

    /**
     * 提交一个任务。
     *
     * @param path       业务路径（如 {@code /services/aigc/text2image/image-synthesis}）
     * @param model      模型名
     * @param prompt     提示词
     * @param parameters 参数（可空 = 无）
     * @param token      取消令牌
     * @return 任务句柄（待处理状态，带任务号）
     */
    public TaskHandle submit(String path, String model, String prompt,
                             Map<String, Object> parameters, CancellationToken token) {
        CancellationToken effective = token == null ? CancellationToken.none() : token;
        effective.throwIfCancelled();
        try {
            String body = mapper.writeValueAsString(new DashScopeTaskDtos.TaskSubmitDto(
                    model, new DashScopeTaskDtos.InputDto(prompt),
                    parameters == null || parameters.isEmpty() ? null : parameters));
            HttpTransport.HttpResponseBody raw = transport.send(
                    connection.url(path), body, connection.headers(), false, effective);
            DashScopeTaskDtos.TaskResponseDto parsed;
            try (InputStream in = raw.body()) {
                parsed = mapper.readValue(in, DashScopeTaskDtos.TaskResponseDto.class);
            }
            effective.throwIfCancelled();
            String taskId = parsed == null || parsed.output() == null ? null : parsed.output().taskId();
            if (taskId == null || taskId.isBlank()) {
                throw new IllegalStateException("llm: 百炼提交任务没有返回 task_id（"
                        + (parsed == null ? "空响应" : "output.task_id 缺失") + "）");
            }
            return TaskHandle.pending(taskId);
        } catch (HttpTransport.TransportStatusException e) {
            throw new StatusError(PROVIDER, e.statusCode(), errorText(e.body()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("dashscope: 提交任务被中断");
        } catch (IOException e) {
            throw new UncheckedIOException("dashscope: 提交任务失败", e);
        }
    }

    /**
     * 刷新一次任务状态（成功时把产物取回来）。
     *
     * @param taskId 任务号
     * @param token  取消令牌
     * @return 任务句柄
     */
    public TaskHandle refresh(String taskId, CancellationToken token) {
        CancellationToken effective = token == null ? CancellationToken.none() : token;
        effective.throwIfCancelled();
        try {
            HttpTransport.HttpResponseBody raw = transport.get(
                    connection.url("/tasks/" + taskId), connection.headers(), effective);
            DashScopeTaskDtos.TaskResponseDto parsed;
            try (InputStream in = raw.body()) {
                parsed = mapper.readValue(in, DashScopeTaskDtos.TaskResponseDto.class);
            }
            effective.throwIfCancelled();
            return toHandle(taskId, parsed, effective);
        } catch (HttpTransport.TransportStatusException e) {
            throw new StatusError(PROVIDER, e.statusCode(), errorText(e.body()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("dashscope: 查询任务被中断");
        } catch (IOException e) {
            throw new UncheckedIOException("dashscope: 查询任务失败", e);
        }
    }

    /** 线格式 → 统一句柄。 */
    private TaskHandle toHandle(String taskId, DashScopeTaskDtos.TaskResponseDto dto,
                                CancellationToken token) {
        DashScopeTaskDtos.OutputDto output = dto == null ? null : dto.output();
        String rawStatus = output == null ? null : output.taskStatus();
        TaskStatus status = toStatus(rawStatus);
        List<Artifact> artifacts = new ArrayList<>();
        if (status == TaskStatus.SUCCEEDED && output != null && output.results() != null) {
            for (DashScopeTaskDtos.ResultDto result : output.results()) {
                if (result == null || result.url() == null || result.url().isBlank()) {
                    continue;
                }
                artifacts.add(download(result.url(), token));
            }
        }
        return switch (status) {
            case SUCCEEDED -> TaskHandle.succeeded(taskId, artifacts);
            case FAILED -> TaskHandle.failed(taskId, failureReason(dto));
            case CANCELED -> TaskHandle.canceled(taskId);
            case PENDING -> TaskHandle.pending(taskId);
            case RUNNING -> TaskHandle.running(taskId);
            case UNKNOWN -> new TaskHandle(taskId, TaskStatus.UNKNOWN, List.of(), null);
        };
    }

    /** 状态映射（不认识的取值落到 UNKNOWN——不猜）。 */
    private static TaskStatus toStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            return TaskStatus.UNKNOWN;
        }
        return switch (rawStatus.trim().toUpperCase(Locale.ROOT)) {
            case "PENDING" -> TaskStatus.PENDING;
            case "RUNNING" -> TaskStatus.RUNNING;
            case "SUCCEEDED" -> TaskStatus.SUCCEEDED;
            case "FAILED" -> TaskStatus.FAILED;
            case "CANCELED", "CANCELLED" -> TaskStatus.CANCELED;
            default -> TaskStatus.UNKNOWN;
        };
    }

    /** 失败原因（子任务失败信息优先；没有就说清楚「服务端没给原因」）。 */
    private static String failureReason(DashScopeTaskDtos.TaskResponseDto dto) {
        if (dto != null) {
            if (dto.output() != null && dto.output().results() != null) {
                for (DashScopeTaskDtos.ResultDto result : dto.output().results()) {
                    if (result == null || result.code() == null || result.code().isBlank()) {
                        continue;
                    }
                    String message = result.message() == null || result.message().isBlank()
                            ? result.code() : result.code() + ": " + result.message();
                    return message;
                }
            }
            if (dto.message() != null && !dto.message().isBlank()) {
                return dto.code() == null || dto.code().isBlank()
                        ? dto.message() : dto.code() + ": " + dto.message();
            }
            if (dto.code() != null && !dto.code().isBlank()) {
                return dto.code();
            }
        }
        return "任务失败（服务端未给原因）";
    }

    /** 取回产物字节（URL 形态）。 */
    private Artifact download(String url, CancellationToken token) {
        try {
            HttpTransport.HttpResponseBody raw = transport.get(url, Map.of(), token);
            byte[] bytes;
            try (InputStream in = raw.body()) {
                bytes = in.readAllBytes();
            }
            token.throwIfCancelled();
            if (bytes.length == 0) {
                throw new IllegalStateException("llm: 百炼产物地址返回了空体: " + url);
            }
            String fileName = fileNameOf(url);
            return new Artifact.InMemory(bytes, mediaTypeOf(fileName), fileName);
        } catch (HttpTransport.TransportStatusException e) {
            throw new StatusError(PROVIDER, e.statusCode(), errorText(e.body()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("dashscope: 下载产物被中断");
        } catch (IOException e) {
            throw new UncheckedIOException("dashscope: 下载产物失败: " + url, e);
        }
    }

    /** 从 URL 里取文件名（去掉查询串——OSS 地址带签名参数）。 */
    static String fileNameOf(String url) {
        String path = url;
        int query = path.indexOf('?');
        if (query >= 0) {
            path = path.substring(0, query);
        }
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        return name.isBlank() ? "artifact.bin" : name;
    }

    /** 按扩展名猜媒体类型（产物形态靠它决定宿主怎么处理）。 */
    static String mediaTypeOf(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        if (lower.endsWith(".gif")) {
            return "image/gif";
        }
        if (lower.endsWith(".mp4")) {
            return "video/mp4";
        }
        if (lower.endsWith(".mov")) {
            return "video/quicktime";
        }
        if (lower.endsWith(".wav")) {
            return "audio/wav";
        }
        if (lower.endsWith(".mp3")) {
            return "audio/mpeg";
        }
        if (lower.endsWith(".pdf")) {
            return "application/pdf";
        }
        return "application/octet-stream";
    }

    /** 非 2xx 的错误文本（百炼的错误体是 {@code {"code":…,"message":…}}）。 */
    private String errorText(String body) {
        if (body == null || body.isBlank()) {
            return "HTTP 错误（响应体为空）";
        }
        try {
            DashScopeTaskDtos.TaskResponseDto error =
                    mapper.readValue(body, DashScopeTaskDtos.TaskResponseDto.class);
            if (error != null && error.message() != null && !error.message().isBlank()) {
                return error.code() == null || error.code().isBlank()
                        ? error.message() : error.code() + ": " + error.message();
            }
        } catch (RuntimeException ignored) {
            // 不是标准错误体：退回摘要
        }
        String trimmed = body.strip();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) + "…" : trimmed;
    }
}
