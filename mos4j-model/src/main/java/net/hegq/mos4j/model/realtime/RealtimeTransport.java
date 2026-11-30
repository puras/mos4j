package net.hegq.mos4j.model.realtime;

import net.hegq.mos4j.core.CancellationToken;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Map;

/**
 * 实时传输 SPI（{@link RealtimeConnection} 的工厂）。
 *
 * <p><b>为什么要 SPI</b>：宿主可能已经有一套 WebSocket 客户端（带代理、
 * 埋点、连接池、mTLS），框架再塞一个 JDK 实现就等于强迫宿主二选一。
 * 框架给缺省实现（{@link JdkWebSocketTransport}），宿主可以换成自己的。
 *
 * <p><b>边界</b>：传输层只管帧的进出，<b>不认识协议语义</b>（不知道 {@code response.audio.delta}
 * 是什么）。语义在方言适配器那一层。
 */
public interface RealtimeTransport {

    /**
     * 建立一条连接。
     *
     * @param endpoint 目标地址（{@code ws://} 或 {@code wss://}）
     * @param headers  附加请求头（鉴权等；可空 = 无）
     * @param timeout  连接超时（可空 = 不设）
     * @param token    取消令牌（可空 = 不取消）
     * @return 已建立的连接
     * @throws IOException 连不上（握手失败 / 连接被拒）
     */
    RealtimeConnection connect(URI endpoint, Map<String, String> headers, Duration timeout,
                                CancellationToken token) throws IOException;
}
