package net.hegq.mos4j.model.file;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Model;
import net.hegq.mos4j.model.Source;

/**
 * 文件解析模型（kind = {@code FILE}）：文档 → 结构化内容。
 *
 * <p><b>为什么是「块」而不是「一段文本」</b>：PDF、Word、PPT 解析出来的是有结构的
 * （标题 / 段落 / 表格 / 图片说明），拍平成一段文本就丢了页码与层级——
 * 宿主再也说不清「这句出自第几页」。{@link ParsedDocument} 保留块序列与页码。
 *
 * <p><b>为什么是异步的</b>：真实的文档解析协议几乎都是「提交 → 排队 → 解析 → 取结果」
 * （大 PDF 要几十秒到几分钟）。把它伪装成一次同步调用，宿主就得在框架里塞一个隐式轮询循环——
 * 而「等多久」「查不动了怎么办」恰恰是宿主该决定的事。所以这里只给两件事：
 * <b>提交</b>与<b>刷新一次</b>。
 *
 * <p><b>轮询节奏归宿主</b>：退避与总超时是宿主策略
 * （{@link net.hegq.mos4j.model.PollingPolicy} 与 {@link net.hegq.mos4j.model.TaskWatcher}
 * 是给异步任务族准备的现成件；本族用自己的句柄类型，宿主写个循环即可）。
 */
public interface FileModel extends Model {

    /**
     * 提交一个解析任务。
     *
     * @param source       文件来源（内存字节 / 本地路径 / 远端地址）
     * @param cancellation 取消令牌
     * @return 任务句柄（待处理状态，带任务号）
     * @throws net.hegq.mos4j.model.StatusError 服务端返回非 2xx（带状态码，供重试策略分类）
     */
    FileHandle submit(Source source, CancellationToken cancellation);

    /**
     * 刷新一次解析状态（成功时带解析结果）。
     *
     * @param handle       当前句柄（带任务号）
     * @param cancellation 取消令牌
     * @return 刷新后的句柄
     */
    FileHandle refresh(FileHandle handle, CancellationToken cancellation);

    /** 提交一个解析任务（不带取消）。 */
    default FileHandle submit(Source source) {
        return submit(source, CancellationToken.none());
    }

    /** 刷新一次解析状态（不带取消）。 */
    default FileHandle refresh(FileHandle handle) {
        return refresh(handle, CancellationToken.none());
    }
}
