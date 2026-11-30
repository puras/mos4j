package net.hegq.mos4j.model;

/**
 * 任务刷新结果：句柄 + 可选进度。
 *
 * <p><b>为什么进度是 {@link Integer} 而不是 {@code int}</b>：{@code null} = 「这次刷新没拿到进度」，
 * {@code 0} = 「服务端说进度是 0%」。把两者混成一个 {@code int}，宿主就会把「不知道」当成
 * 「刚开始」——进度条会假装在动。
 *
 * <p><b>为什么单独一个类型而不是塞进 {@link TaskHandle}</b>：{@code TaskHandle} 是公共底座，
 * 早于「进度」这个概念落地（改了它就是改所有已落地的方言）。进度是可选信息，
 * 用一个带默认实现的新方法挂上去，老的 {@link TaskPoller} 实现不受影响。
 *
 * @param handle          刷新后的句柄
 * @param progressPercent 进度百分比（可空 = 服务端没给；取值 0–100）
 */
public record TaskUpdate(TaskHandle handle, Integer progressPercent) {

    /**
     * @param handle          句柄（可空 = 非法）
     * @param progressPercent 进度（可空 = 不知道；不在 0–100 = 非法）
     */
    public TaskUpdate {
        if (handle == null) {
            throw new IllegalArgumentException("llm: 任务刷新结果没有句柄");
        }
        if (progressPercent != null && (progressPercent < 0 || progressPercent > 100)) {
            throw new IllegalArgumentException("llm: 任务进度必须在 0–100 之间: " + progressPercent);
        }
    }

    /** 只有句柄（进度未知）。 */
    public static TaskUpdate of(TaskHandle handle) {
        return new TaskUpdate(handle, null);
    }

    /** 句柄 + 进度。 */
    public static TaskUpdate of(TaskHandle handle, Integer progressPercent) {
        return new TaskUpdate(handle, progressPercent);
    }
}
