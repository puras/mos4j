package net.hegq.mos4j.model.realtime;

import java.io.IOException;
import java.time.Duration;

/**
 * 一次实时会话（模型视角）。
 *
 * <p><b>会话是双向的</b>：宿主往里写事件（用户说话），从里读事件（模型说话）。
 * 这与 chat 的「一次请求 → 一次响应」不同，也与流式 chat 的「只出不进」不同——
 * 实时会话在模型说话的同时，宿主还在往里写。
 *
 * <p><b>生命周期</b>：{@code open()} → 反复 {@code send / receive} → {@code close()}。
 * 会话关闭后 {@code receive} 返回 {@code null}（不再有事件），不抛异常——
 * 「对话结束」是正常结局，不是错误。
 */
public interface RealtimeSession extends AutoCloseable {

    /**
     * 往会话里写一个事件。
     *
     * @param event 事件
     * @throws IOException 连接断了（发送失败）
     */
    void send(RealtimeEvent event) throws IOException;

    /**
     * 读一个事件。
     *
     * @param timeout 最长等待（可空 = 一直等）
     * @return 事件；超时或会话已结束返回 {@code null}
     * @throws IOException 连接断了（读失败）
     */
    RealtimeEvent receive(Duration timeout) throws IOException;

    /** 会话是否还开着。 */
    boolean isOpen();

    /** 关闭会话（幂等）。 */
    @Override
    void close();
}
