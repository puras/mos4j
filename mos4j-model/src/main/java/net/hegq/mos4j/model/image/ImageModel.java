package net.hegq.mos4j.model.image;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Model;
import net.hegq.mos4j.model.TaskHandle;
import net.hegq.mos4j.model.TaskPoller;

/**
 * 图像生成模型（kind = {@code IMAGE}）：提交 → 轮询 → 取产物。
 *
 * <p><b>为什么不是「一次调用直接回图片」</b>：图像（尤其视频）生成是长时任务——
 * 服务端先收下请求给一个任务号，之后才慢慢算。把它伪装成一次调用，
 * 宿主就得在框架里塞一个隐式轮询循环，而「等多久」「查不动了怎么办」
 * 恰恰是宿主该决定的事。所以这里只给两件事：<b>提交</b>与<b>刷新一次</b>。
 *
 * <p><b>轮询用 {@link TaskPoller}</b>（继承在本接口上）：谁创建的模型谁最清楚怎么查它。
 * 退避与总超时是宿主策略——{@link net.hegq.mos4j.model.TaskWatcher} 是可选工具，
 * 框架不自动调用。
 *
 * <p><b>取消语义</b>：协作式（见 {@link CancellationToken}）。
 * 取消只停本地流程；远端任务是否继续由服务端决定（有的方言支持取消远端任务，
 * 那属于方言私有能力，不进这个契约）。
 */
public interface ImageModel extends Model, TaskPoller {

    /**
     * 提交一个生成任务。
     *
     * @param request      请求（提示词 + 可选尺寸）
     * @param cancellation 取消令牌
     * @return 任务句柄（{@link net.hegq.mos4j.model.TaskStatus#PENDING}，带任务号）
     * @throws net.hegq.mos4j.model.StatusError 服务端返回非 2xx（带状态码，供重试策略分类）
     */
    TaskHandle submit(ImageRequest request, CancellationToken cancellation);

    /** 提交一个生成任务（不带取消）。 */
    default TaskHandle submit(ImageRequest request) {
        return submit(request, CancellationToken.none());
    }
}
