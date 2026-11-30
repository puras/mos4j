package net.hegq.mos4j.model.rerank;

import java.util.List;

/**
 * 一次重排序请求：查询 + 候选文档 + 可选截断。
 *
 * @param query     查询（空白 = 非法：rerank 是「相对查询的相关性」，没有查询就没有语义）
 * @param documents 候选文档（至少一篇；不可变副本，<b>下标即结果里的 {@code index}</b>）
 * @param topN      只返回前 N 条（可空 = 全返回；给了就必须是正数）
 */
public record RerankRequest(String query, List<String> documents, Integer topN) {

    /**
     * @param query     查询（可空 / 空白 = 非法）
     * @param documents 候选文档（可空 / 空表 / 含空白项 = 非法）
     * @param topN      截断条数（可空；给了就必须 ≥ 1）
     */
    public RerankRequest {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("llm: 重排序请求没有查询");
        }
        if (documents == null || documents.isEmpty()) {
            throw new IllegalArgumentException("llm: 重排序请求没有候选文档");
        }
        for (int i = 0; i < documents.size(); i++) {
            String document = documents.get(i);
            if (document == null || document.isBlank()) {
                throw new IllegalArgumentException("llm: 重排序请求的第 " + i + " 篇候选为空白");
            }
        }
        documents = List.copyOf(documents);
        if (topN != null && topN < 1) {
            throw new IllegalArgumentException("llm: 重排序的 topN 必须是正数（给的是 " + topN + "）");
        }
    }

    /**
     * 全量返回的请求。
     *
     * @param query     查询
     * @param documents 候选文档
     * @return 请求
     */
    public static RerankRequest of(String query, List<String> documents) {
        return new RerankRequest(query, documents, null);
    }

    /**
     * 截断到前 {@code topN} 条的请求。
     *
     * @param query     查询
     * @param documents 候选文档
     * @param topN      截断条数
     * @return 请求
     */
    public static RerankRequest of(String query, List<String> documents, int topN) {
        return new RerankRequest(query, documents, topN);
    }

    /** 候选文档篇数。 */
    public int size() {
        return documents.size();
    }
}