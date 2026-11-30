package net.hegq.mos4j.model.realtime;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Model;

import java.io.IOException;

/**
 * 实时双工模型（kind = {@code REALTIME}）：开一条会说话的连接。
 *
 * <p><b>为什么不是 chat 的一个变体</b>：chat 是一次一问一答；实时是常驻连接，
 * 双方同时说话。它的生命周期、错误语义、取消语义都不同，硬塞进 chat 会把
 * 「流式响应」和「双向会话」混成一件事。
 *
 * <p><b>取消语义</b>：协作式（见 {@link CancellationToken}）。
 * 令牌触发时连接被中断——不是「下次调用时报错」，是真的断开。
 */
public interface RealtimeModel extends Model {

    /**
     * 开一条会话。
     *
     * @param options 会话配置（可空 = 用缺省）
     * @param token   取消令牌（可空 = 不取消）
     * @return 会话（宿主负责关闭）
     * @throws IOException 连不上（握手失败 / 连接被拒）
     */
    RealtimeSession open(RealtimeOptions options, CancellationToken token) throws IOException;

    /** 开一条会话（不带取消）。 */
    default RealtimeSession open(RealtimeOptions options) throws IOException {
        return open(options, CancellationToken.none());
    }
}
