package net.hegq.mos4j.model.file;

import net.hegq.mos4j.model.TaskStatus;

/**
 * 文件解析任务的句柄（任务号 + 状态 + 解析结果 + 失败原因）。
 *
 * <p><b>为什么不是 {@link net.hegq.mos4j.model.TaskHandle}</b>：{@code TaskHandle} 装的是
 * <b>二进制产物</b>（{@link net.hegq.mos4j.model.Artifact}），而文件解析的结果是
 * <b>结构化文本</b>（块 + 页码）。把解析结果塞进 {@code Artifact} 就等于把它拍平成 JSON 字节——
 * 恰好丢掉了这一族承诺保留的结构。所以这里另立一个同形的句柄。
 *
 * <p><b>规则与 {@code TaskHandle} 一致</b>：任务号必须有、失败必须带原因、成功不带原因。
 *
 * @param taskId       任务号（厂商侧的唯一标识；这里就是轮询地址）
 * @param status       当前状态
 * @param document     解析结果（仅成功时有）
 * @param errorMessage 失败原因（仅失败时有）
 */
public record FileHandle(String taskId, TaskStatus status, ParsedDocument document,
                         String errorMessage) {

    /**
     * @param taskId       任务号（可空 / 空白 = 非法）
     * @param status       状态（可空 = 非法）
     * @param document     解析结果（可空 = 还没好）
     * @param errorMessage 失败原因（可空）
     */
    public FileHandle {
        if (taskId == null || taskId.isBlank()) {
            throw new IllegalArgumentException("llm: 文件解析任务没有任务号");
        }
        status = java.util.Objects.requireNonNull(status, "llm: 文件解析任务没有状态");
        boolean hasMessage = errorMessage != null && !errorMessage.isBlank();
        if (status == TaskStatus.FAILED && !hasMessage) {
            throw new IllegalArgumentException("llm: 失败的文件解析任务必须带失败原因");
        }
        if (status == TaskStatus.SUCCEEDED && hasMessage) {
            throw new IllegalArgumentException("llm: 成功的文件解析任务不该带失败原因");
        }
    }

    /** 已提交。 */
    public static FileHandle pending(String taskId) {
        return new FileHandle(taskId, TaskStatus.PENDING, null, null);
    }

    /** 执行中。 */
    public static FileHandle running(String taskId) {
        return new FileHandle(taskId, TaskStatus.RUNNING, null, null);
    }

    /** 成功完成。 */
    public static FileHandle succeeded(String taskId, ParsedDocument document) {
        return new FileHandle(taskId, TaskStatus.SUCCEEDED, document, null);
    }

    /** 失败。 */
    public static FileHandle failed(String taskId, String errorMessage) {
        return new FileHandle(taskId, TaskStatus.FAILED, null, errorMessage);
    }

    /** 已取消。 */
    public static FileHandle canceled(String taskId) {
        return new FileHandle(taskId, TaskStatus.CANCELED, null, null);
    }

    /** 是否终态（不会再变）。 */
    public boolean terminal() {
        return status.terminal();
    }
}
