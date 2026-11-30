package net.hegq.mos4j.model.realtime;

import java.io.IOException;
import java.time.Duration;

/**
 * 一条已建立的实时连接（传输层视角）。
 *
 * <p><b>为什么是独立传输而不是复用 HTTP</b>：HTTP 是「一问一答 + 半双工流」，
 * 实时是「一条连接上双方同时说话」。把长连接塞进请求 / 响应契约，
 * 就会出现「响应体永远不结束」「状态码在连接中途才出现」这类没法建模的东西。
 * 所以这里是另一套契约：帧进、帧出。
 *
 * <p><b>取消语义</b>：协作式（见 {@link net.hegq.mos4j.core.CancellationToken}）。
 * 令牌触发时连接被中断（底层 socket 真的断掉，不是只置一个标志）。
 */
public interface RealtimeConnection extends AutoCloseable {

    /**
     * 发一个文本帧。
     *
     * @param payload 文本内容
     * @throws IOException 连接断了（发送失败）
     */
    void sendText(String payload) throws IOException;

    /**
     * 发一个二进制帧（音频增量）。
     *
     * @param payload 字节
     * @throws IOException 连接断了（发送失败）
     */
    void sendBinary(byte[] payload) throws IOException;

    /**
     * 收一帧。
     *
     * @param timeout 最长等待（可空 = 不超时，一直等）
     * @return 帧；超时返回 {@code null}；连接已关闭返回 {@code null}
     * @throws IOException 连接断了（读失败）
     */
    RealtimeFrame receive(Duration timeout) throws IOException;

    /** 连接是否还开着。 */
    boolean isOpen();

    /** 关闭连接（幂等）。 */
    @Override
    void close();
}
