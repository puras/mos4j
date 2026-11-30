package net.hegq.mos4j.model.protocol.dashscope.video;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.TaskHandle;
import net.hegq.mos4j.model.protocol.dashscope.DashScopeConnection;
import net.hegq.mos4j.model.protocol.dashscope.DashScopeTaskClient;
import net.hegq.mos4j.model.transport.HttpTransport;
import net.hegq.mos4j.model.video.VideoModel;
import net.hegq.mos4j.model.video.VideoRequest;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 百炼原生方言的视频生成适配器（万相文生视频：提交 → 轮询 → 取产物）。
 *
 * <p><b>报文形状</b>（百炼公开文档）：
 * <pre>
 * POST {base}/services/aigc/video-generation/video-synthesis
 * {"model":"…","input":{"prompt":"…"},"parameters":{"size":"1280x720","duration":5}}
 * → {"output":{"task_id":"…","task_status":"PENDING"}}
 * </pre>
 *
 * <p><b>产物是远端地址</b>：百炼回的是 URL（有效期 24 小时），
 * 刷新时把字节取回来交成 {@link net.hegq.mos4j.model.Artifact.InMemory}；
 * 落盘由宿主用 {@link net.hegq.mos4j.model.ArtifactSink} 决定。
 */
public final class DashScopeVideoModel implements VideoModel {

    /** 提供方 id（Describe / 日志报它，与注册表名字同源）。 */
    public static final String PROVIDER = DashScopeTaskClient.PROVIDER;

    /** 业务路径（万相文生视频）。 */
    private static final String PATH = "/services/aigc/video-generation/video-synthesis";

    /** 缺省模型名（宿主没指定时用这个）。 */
    public static final String DEFAULT_MODEL = "wan2.6-t2v";

    private final DashScopeConnection connection;
    private final String model;
    private final DashScopeTaskClient client;

    /**
     * @param connection 连接面（可空 = 全缺省）
     * @param model      模型名（如 {@code wan2.6-t2v}）
     */
    public DashScopeVideoModel(DashScopeConnection connection, String model) {
        this(connection, model, new HttpTransport(
                connection == null ? DashScopeConnection.DEFAULT_TIMEOUT : connection.normalized().timeout()));
    }

    /**
     * @param connection 连接面（可空 = 全缺省）
     * @param model      模型名
     * @param transport  传输层（宿主可注入以复用连接池）
     */
    public DashScopeVideoModel(DashScopeConnection connection, String model, HttpTransport transport) {
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException("llm: 视频模型名不能为空");
        }
        this.connection = connection == null ? DashScopeConnection.of(null, null) : connection.normalized();
        this.model = model;
        this.client = new DashScopeTaskClient(this.connection, transport);
    }

    /** 模型名（装配与 Describe 用）。 */
    public String model() {
        return model;
    }

    @Override
    public String provider() {
        return PROVIDER;
    }

    @Override
    public TaskHandle submit(VideoRequest request, CancellationToken cancellation) {
        if (request == null) {
            throw new IllegalArgumentException("llm: 视频请求不能为空");
        }
        Map<String, Object> parameters = new LinkedHashMap<>();
        if (request.size() != null) {
            parameters.put("size", request.size());
        }
        if (request.durationSeconds() != null) {
            parameters.put("duration", request.durationSeconds());
        }
        return client.submit(PATH, model, request.prompt(), parameters, cancellation);
    }

    @Override
    public TaskHandle refresh(TaskHandle handle) {
        if (handle == null) {
            throw new IllegalArgumentException("llm: 任务句柄不能为空");
        }
        return client.refresh(handle.taskId(), null);
    }
}
