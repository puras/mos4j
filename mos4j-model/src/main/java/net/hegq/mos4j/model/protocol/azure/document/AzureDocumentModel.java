package net.hegq.mos4j.model.protocol.azure.document;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Source;
import net.hegq.mos4j.model.StatusError;
import net.hegq.mos4j.model.TaskStatus;
import net.hegq.mos4j.model.file.Block;
import net.hegq.mos4j.model.file.FileHandle;
import net.hegq.mos4j.model.file.FileModel;
import net.hegq.mos4j.model.file.ParsedDocument;
import net.hegq.mos4j.model.transport.HttpTransport;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Azure 文档智能（Document Intelligence）方言的文件解析适配器。
 *
 * <p><b>报文形状</b>（微软公开文档）：
 * <pre>
 * 提交：POST {endpoint}/documentintelligence/documentModels/{modelId}:analyze?api-version=2024-11-30
 *       {"base64Source":"…"} 或 {"urlSource":"https://…"}
 *       → 202 + 响应头 Operation-Location（轮询地址就在这里）
 * 查询：GET {Operation-Location}
 *       → {"status":"succeeded","analyzeResult":{"pages":[{"pageNumber":1,"lines":[…]}]}}
 * </pre>
 *
 * <p><b>为什么任务号就是轮询地址</b>：这一族的轮询地址带版本号与结果 id，
 * 从服务端给的原文回查最保险（自己拼地址会在版本升级时错）。
 * {@link FileHandle#taskId()} 因此是一个地址——它对宿主是不透明标识。
 *
 * <p><b>块怎么来</b>：页 → 行 → 块；表格另算一块（渲染成制表符分隔的文本）。
 * 服务端没给页码时 {@code page} 为空——不编页码。
 */
public final class AzureDocumentModel implements FileModel {

    /** 提供方 id（Describe / 日志报它，与注册表名字同源）。 */
    public static final String PROVIDER = "azure-doc";

    /** 轮询地址所在的响应头。 */
    private static final String OPERATION_LOCATION = "Operation-Location";

    private final AzureDocumentConnection connection;
    private final HttpTransport transport;
    private final ObjectMapper mapper = new ObjectMapper();

    /**
     * @param connection 连接面（可空 = 全缺省）
     */
    public AzureDocumentModel(AzureDocumentConnection connection) {
        this(connection, null);
    }

    /**
     * @param connection 连接面（可空 = 全缺省）
     * @param transport  传输层（宿主可注入以复用连接池）
     */
    public AzureDocumentModel(AzureDocumentConnection connection, HttpTransport transport) {
        this.connection = connection == null
                ? new AzureDocumentConnection(null, null, null, null) : connection.normalized();
        this.transport = transport == null
                ? new HttpTransport(java.time.Duration.ofSeconds(120))
                : transport;
    }

    /** 模型 id（装配与 Describe 用）。 */
    public String model() {
        return connection.normalized().modelId();
    }

    @Override
    public String provider() {
        return PROVIDER;
    }

    @Override
    public FileHandle submit(Source source, CancellationToken cancellation) {
        if (source == null) {
            throw new IllegalArgumentException("llm: 文件来源不能为空");
        }
        CancellationToken effective = cancellation == null ? CancellationToken.none() : cancellation;
        effective.throwIfCancelled();
        try {
            String body = mapper.writeValueAsString(requestOf(source));
            HttpTransport.HttpResponseBody raw = transport.send(
                    connection.analyzeUrl(), body, connection.headers(), false, effective);
            try (InputStream in = raw.body()) {
                in.readAllBytes();
            }
            effective.throwIfCancelled();
            String operation = raw.header(OPERATION_LOCATION);
            if (operation.isBlank()) {
                throw new IllegalStateException("llm: 文档解析提交成功但没有返回 " + OPERATION_LOCATION
                        + "（没法轮询）");
            }
            return FileHandle.pending(operation);
        } catch (HttpTransport.TransportStatusException e) {
            throw new StatusError(PROVIDER, e.statusCode(), errorText(e.body()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("azure-doc: 提交解析任务被中断");
        } catch (IOException e) {
            throw new UncheckedIOException("azure-doc: 提交解析任务失败", e);
        }
    }

    @Override
    public FileHandle refresh(FileHandle handle, CancellationToken cancellation) {
        if (handle == null) {
            throw new IllegalArgumentException("llm: 任务句柄不能为空");
        }
        CancellationToken effective = cancellation == null ? CancellationToken.none() : cancellation;
        effective.throwIfCancelled();
        try {
            HttpTransport.HttpResponseBody raw = transport.get(
                    handle.taskId(), connection.headers(), effective);
            AzureDocumentDtos.AnalyzeResponseDto parsed;
            try (InputStream in = raw.body()) {
                parsed = mapper.readValue(in, AzureDocumentDtos.AnalyzeResponseDto.class);
            }
            effective.throwIfCancelled();
            return toHandle(handle.taskId(), parsed);
        } catch (HttpTransport.TransportStatusException e) {
            throw new StatusError(PROVIDER, e.statusCode(), errorText(e.body()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException("azure-doc: 查询解析任务被中断");
        } catch (IOException e) {
            throw new UncheckedIOException("azure-doc: 查询解析任务失败", e);
        }
    }

    /** 请求体：字节走 base64，远端地址走 urlSource（协议自己的字段，不由框架下载）。 */
    private java.util.Map<String, String> requestOf(Source source) {
        java.util.Map<String, String> body = new java.util.LinkedHashMap<>();
        if (source instanceof Source.OnUrl url) {
            body.put("urlSource", url.url().toString());
            return body;
        }
        byte[] bytes = source.readAll();
        body.put("base64Source", Base64.getEncoder().encodeToString(bytes));
        return body;
    }

    /** 线格式 → 统一句柄。 */
    private FileHandle toHandle(String taskId, AzureDocumentDtos.AnalyzeResponseDto dto) {
        String status = dto == null ? null : dto.status();
        TaskStatus mapped = toStatus(status);
        return switch (mapped) {
            case SUCCEEDED -> FileHandle.succeeded(taskId, toDocument(dto.analyzeResult()));
            case FAILED -> FileHandle.failed(taskId, failureReason(dto));
            case CANCELED -> FileHandle.canceled(taskId);
            case PENDING -> FileHandle.pending(taskId);
            case RUNNING -> FileHandle.running(taskId);
            case UNKNOWN -> new FileHandle(taskId, TaskStatus.UNKNOWN, null, null);
        };
    }

    /** 状态映射（不认识的取值落到 UNKNOWN——不猜）。 */
    private static TaskStatus toStatus(String status) {
        if (status == null || status.isBlank()) {
            return TaskStatus.UNKNOWN;
        }
        return switch (status.trim().toLowerCase(Locale.ROOT)) {
            case "notstarted" -> TaskStatus.PENDING;
            case "running" -> TaskStatus.RUNNING;
            case "succeeded" -> TaskStatus.SUCCEEDED;
            case "failed" -> TaskStatus.FAILED;
            case "canceled", "cancelled" -> TaskStatus.CANCELED;
            default -> TaskStatus.UNKNOWN;
        };
    }

    /** 失败原因（服务端给了就用，没给就说清楚）。 */
    private static String failureReason(AzureDocumentDtos.AnalyzeResponseDto dto) {
        if (dto != null && dto.error() != null) {
            String message = dto.error().message();
            String code = dto.error().code();
            if (message != null && !message.isBlank()) {
                return code == null || code.isBlank() ? message : code + ": " + message;
            }
            if (code != null && !code.isBlank()) {
                return code;
            }
        }
        return "解析失败（服务端未给原因）";
    }

    /** 解析结果 → 块序列（页 → 行；表格另算一块）。 */
    private static ParsedDocument toDocument(AzureDocumentDtos.AnalyzeResultDto result) {
        List<Block> blocks = new ArrayList<>();
        if (result != null && result.pages() != null) {
            for (AzureDocumentDtos.PageDto page : result.pages()) {
                Integer pageNumber = page == null ? null : page.pageNumber();
                if (page != null && page.lines() != null) {
                    for (AzureDocumentDtos.LineDto line : page.lines()) {
                        if (line != null && line.content() != null && !line.content().isBlank()) {
                            blocks.add(new Block("line", line.content(), pageNumber));
                        }
                    }
                }
                if (page != null && page.tables() != null) {
                    for (AzureDocumentDtos.TableDto table : page.tables()) {
                        String rendered = renderTable(table);
                        if (!rendered.isBlank()) {
                            blocks.add(new Block("table", rendered, pageNumber));
                        }
                    }
                }
            }
        }
        if (blocks.isEmpty() && result != null && result.content() != null
                && !result.content().isBlank()) {
            blocks.add(new Block("text", result.content(), null));
        }
        // 用量：这家的口径是页数与词数，不是 token——不假装成 token。
        return new ParsedDocument(blocks, null);
    }

    /** 表格渲染成制表符分隔的文本（宿主要 markdown 可以自己转）。 */
    private static String renderTable(AzureDocumentDtos.TableDto table) {
        if (table == null || table.cells() == null || table.cells().isEmpty()) {
            return "";
        }
        int rows = table.rowCount() == null ? 0 : table.rowCount();
        int columns = table.columnCount() == null ? 0 : table.columnCount();
        Map<Integer, Map<Integer, String>> grid = new LinkedHashMap<>();
        int maxRow = rows - 1;
        int maxColumn = columns - 1;
        for (AzureDocumentDtos.CellDto cell : table.cells()) {
            if (cell == null) {
                continue;
            }
            int row = cell.rowIndex() == null ? 0 : cell.rowIndex();
            int column = cell.columnIndex() == null ? 0 : cell.columnIndex();
            maxRow = Math.max(maxRow, row);
            maxColumn = Math.max(maxColumn, column);
            grid.computeIfAbsent(row, key -> new LinkedHashMap<>())
                    .put(column, cell.content() == null ? "" : cell.content());
        }
        StringBuilder text = new StringBuilder();
        for (int row = 0; row <= maxRow; row++) {
            if (row > 0) {
                text.append('\n');
            }
            Map<Integer, String> cells = grid.get(row);
            for (int column = 0; column <= maxColumn; column++) {
                if (column > 0) {
                    text.append('\t');
                }
                text.append(cells == null ? "" : cells.getOrDefault(column, ""));
            }
        }
        return text.toString();
    }

    /** 非 2xx 的错误文本。 */
    private String errorText(String body) {
        if (body == null || body.isBlank()) {
            return "HTTP 错误（响应体为空）";
        }
        try {
            AzureDocumentDtos.AnalyzeResponseDto error =
                    mapper.readValue(body, AzureDocumentDtos.AnalyzeResponseDto.class);
            if (error != null && error.error() != null && error.error().message() != null) {
                return error.error().message();
            }
        } catch (RuntimeException ignored) {
            // 不是标准错误体：退回摘要。
        }
        String trimmed = body.strip();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) + "…" : trimmed;
    }
}
