package net.hegq.mos4j.model.embedding;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Model;

/**
 * 文本嵌入模型（kind = {@code EMBEDDING}）：一次 JSON 同步调用。
 *
 * <p><b>为什么只有同步一个方法</b>：embedding 的形状是「一批文本进、一批向量出」，
 * 没有流式（向量没法边算边用）、没有异步任务（服务端一次就回）。给它加
 * {@code embedStream} 只会长出一个没人用的方法——不是所有 kind 都该有五件套。
 *
 * <p><b>没有 {@code capabilities()}</b>：能力位是 chat 协议内部的概念
 * （见 {@code chat.Capability}）。embedding 的差异（维度、是否支持 Matryoshka 截断）
 * 由 {@link EmbeddingRequest#dimensions()} 与方言配置表达，不搞一套「embedding 能力位」。
 *
 * <p><b>取消语义</b>：与其他族一致——协作式（见 {@link CancellationToken}），
 * 实现必须在发请求前与读取响应后检查令牌。
 */
public interface EmbeddingModel extends Model {

    /**
     * 把一批文本嵌成向量。
     *
     * <p><b>顺序保证</b>：返回的 {@link EmbeddingResponse#vectors()} 与
     * {@link EmbeddingRequest#inputs()} <b>按下标一一对应</b>（第 i 个向量就是第 i 段文本的）。
     * 服务端返回乱序时由方言层按 {@code index} 归位——错配是静默的（向量本身看不出对错），
     * 所以这件事必须由框架保证，不能指望调用方核对。
     *
     * @param request      请求（批量文本 + 可选维度）
     * @param cancellation 取消令牌
     * @return 向量 + 用量
     * @throws net.hegq.mos4j.model.StatusError                    服务端返回非 2xx（带状态码，供重试策略分类）
     * @throws net.hegq.mos4j.model.chat.EmptyResponseException      服务端回了空体 / 空向量（瞬时故障，值得重试）
     */
    EmbeddingResponse embed(EmbeddingRequest request, CancellationToken cancellation);

    /** 把一批文本嵌成向量（不带取消）。 */
    default EmbeddingResponse embed(EmbeddingRequest request) {
        return embed(request, CancellationToken.none());
    }
}