package net.hegq.mos4j.model.protocol.dashscope.image;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.TaskHandle;
import net.hegq.mos4j.model.image.ImageModel;
import net.hegq.mos4j.model.image.ImageRequest;
import net.hegq.mos4j.model.protocol.dashscope.DashScopeConnection;
import net.hegq.mos4j.model.protocol.dashscope.DashScopeTaskClient;
import net.hegq.mos4j.model.transport.HttpTransport;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 百炼原生方言的图像生成适配器（万相文生图：提交 → 轮询 → 取产物）。
 *
 * <p><b>报文形状</b>（百炼公开文档）：
 * <pre>
 * POST {base}/services/aigc/text2image/image-synthesis
 * {"model":"…","input":{"prompt":"…"},"parameters":{"size":"1024x1024"}}
 * → {"output":{"task_id":"…","task_status":"PENDING"}}
 * </pre>
 *
 * <p><b>状态机不在方言层</b>：适配器只给「提交」与「刷新一次」，
 * 轮询节奏与总超时由宿主决定（{@link net.hegq.mos4j.model.TaskWatcher} 是可选工具）。
 */
public final class DashScopeImageModel implements ImageModel {

    /** 提供方 id（Describe / 日志报它，与注册表名字同源）。 */
    public static final String PROVIDER = DashScopeTaskClient.PROVIDER;

    /** 业务路径（万相文生图）。 */
    private static final String PATH = "/services/aigc/text2image/image-synthesis";

    /** 缺省模型名（宿主没指定时用这个）。 */
    public static final String DEFAULT_MODEL = "wan2.2-t2i-plus";

    private final DashScopeConnection connection;
    private final String model;
    private final DashScopeTaskClient client;

    /**
     * @param connection 连接面（可空 = 全缺省）
     * @param model      模型名（如 {@code wan2.2-t2i-plus}）
     */
    public DashScopeImageModel(DashScopeConnection connection, String model) {
        this(connection, model, new HttpTransport(
                connection == null ? DashScopeConnection.DEFAULT_TIMEOUT : connection.normalized().timeout()));
    }

    /**
     * @param connection 连接面（可空 = 全缺省）
     * @param model      模型名
     * @param transport  传输层（宿主可注入以复用连接池）
     */
    public DashScopeImageModel(DashScopeConnection connection, String model, HttpTransport transport) {
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException("llm: 图像模型名不能为空");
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
    public TaskHandle submit(ImageRequest request, CancellationToken cancellation) {
        if (request == null) {
            throw new IllegalArgumentException("llm: 图像请求不能为空");
        }
        Map<String, Object> parameters = new LinkedHashMap<>();
        if (request.size() != null) {
            parameters.put("size", request.size());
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
