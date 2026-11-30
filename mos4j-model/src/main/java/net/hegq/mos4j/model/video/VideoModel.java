package net.hegq.mos4j.model.video;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Model;
import net.hegq.mos4j.model.TaskHandle;
import net.hegq.mos4j.model.TaskPoller;

/**
 * 视频生成模型（kind = {@code VIDEO}）：提交 → 轮询 → 取产物。
 *
 * <p>形状与 {@link net.hegq.mos4j.model.image.ImageModel} 相同，区别只在产物更大、
 * 任务更长（分钟级），所以宿主更可能想「提交完先返回，回头再看」。
 *
 * <p><b>轮询用 {@link TaskPoller}</b>（继承在本接口上）：谁创建的模型谁最清楚怎么查它。
 * 退避与总超时是宿主策略——{@link net.hegq.mos4j.model.TaskWatcher} 是可选工具，框架不自动调用。
 *
 * <p><b>取消语义</b>：协作式（见 {@link CancellationToken}）。取消只停本地流程；
 * 远端任务是否继续由服务端决定。
 */
public interface VideoModel extends Model, TaskPoller {

    /**
     * 提交一个生成任务。
     *
     * @param request      请求（提示词 + 可选尺寸 / 时长）
     * @param cancellation 取消令牌
     * @return 任务句柄（{@link net.hegq.mos4j.model.TaskStatus#PENDING}，带任务号）
     * @throws net.hegq.mos4j.model.StatusError 服务端返回非 2xx（带状态码，供重试策略分类）
     */
    TaskHandle submit(VideoRequest request, CancellationToken cancellation);

    /** 提交一个生成任务（不带取消）。 */
    default TaskHandle submit(VideoRequest request) {
        return submit(request, CancellationToken.none());
    }
}
