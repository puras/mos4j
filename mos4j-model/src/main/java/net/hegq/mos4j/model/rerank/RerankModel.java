package net.hegq.mos4j.model.rerank;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Model;

/**
 * 重排序模型（kind = {@code RERANK}）：给「查询 × 候选文档」打分并降序返回。
 *
 * <p><b>为什么它和 embedding 分开</b>：两者都是「一次 JSON 同步」，但语义不同——
 * embedding 产出向量（供本地索引/相似度用，与查询无关），rerank 产出<b>相对这个查询</b>的
 * 相关性分数（必须有 query 在场）。合并成一个接口会让「只做 embedding 的服务」被迫实现
 * 一个永远抛 {@code UnsupportedOperationException} 的方法。
 *
 * <p><b>与 retrieval 的分工</b>：向量召回（ANN）不在 SDK 里——那是存储层的事；
 * SDK 只提供「把候选按相关性重排」这一次模型调用。
 */
public interface RerankModel extends Model {

    /**
     * 对候选文档重排序。
     *
     * @param request      请求（查询 + 候选 + 可选截断）
     * @param cancellation 取消令牌
     * @return 结果（按下标降序，带原始下标）
     * @throws net.hegq.mos4j.model.StatusError 服务端返回非 2xx（带状态码，供重试策略分类）
     */
    RerankResponse rerank(RerankRequest request, CancellationToken cancellation);

    /** 对候选文档重排序（不带取消）。 */
    default RerankResponse rerank(RerankRequest request) {
        return rerank(request, CancellationToken.none());
    }
}