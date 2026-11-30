package net.hegq.mos4j.model.rerank;

import net.hegq.mos4j.model.Usage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * 一次重排序的响应：按分数降序的结果 + 用量。
 *
 * <p><b>降序是契约的一部分</b>：第一个必须是最相关的。这条不靠约定维持——构造时排好
 * （同分保持原顺序：同分的相对次序是服务端的语义，不该被改写）。不这样做的话，
 * 每个组装方都要记得排一遍，而忘了排的后果是宿主直接读了错的第一个。
 *
 * @param results 结果（已按分数降序；可为空表 = 服务端认为没有一条相关）
 * @param usage   用量（可空 = 服务端没报；不造 {@code RerankUsage}——口径就一套）
 */
public record RerankResponse(List<RerankResult> results, Usage usage) {

    /**
     * @param results 结果（空表合法；含 null = 非法）
     * @param usage   用量（可空 = 未报）
     */
    public RerankResponse {
        // 这里不能用 List.copyOf：它碰到 null 元素会抛 NPE——而「结果里有 null」
        // 是本构造器要给出的明确错误（带「第几条」的下标），不该以 NPE 的形式漏出去。
        List<RerankResult> copied = results == null ? List.of() : new ArrayList<>(results);
        for (int i = 0; i < copied.size(); i++) {
            if (copied.get(i) == null) {
                throw new IllegalArgumentException("llm: 重排序响应的第 " + i + " 条结果为 null");
            }
        }
        // 降序在构造时保证：字段的语义（「第一个就是最相关的」）由类型守住，
        // 而不是靠每个组装方记得排——忘了排的后果是宿主直接读了错的第一个。
        // 同分时保持原顺序（稳定排序）：同分的相对次序是服务端的语义，不该被改写。
        copied.sort(Comparator.comparingDouble(RerankResult::score).reversed());
        results = Collections.unmodifiableList(copied);
    }

    /** 结果条数。 */
    public int size() {
        return results.size();
    }

    /** 是否没有任何结果。 */
    public boolean isEmpty() {
        return results.isEmpty();
    }

    /** 最相关的一条（没有结果时为空）。 */
    public Optional<RerankResult> top() {
        return results.isEmpty() ? Optional.empty() : Optional.of(results.get(0));
    }

    /**
     * 某一篇候选的分数（按原始下标查）。
     *
     * <p>宿主拿到的候选数组是原始顺序的，用这个方法直接把分数贴回去。
     *
     * @param documentIndex 候选的原始下标
     * @return 分数（该候选没被评分时为空）
     */
    public OptionalDouble scoreOf(int documentIndex) {
        for (RerankResult result : results) {
            if (result.index() == documentIndex) {
                return OptionalDouble.of(result.score());
            }
        }
        return OptionalDouble.empty();
    }

    /**
     * 按分数降序的原始下标序列（宿主想直接重排自己的数组时用）。
     *
     * @return 下标列表（降序即相关性从高到低）
     */
    public List<Integer> order() {
        return results.stream().map(RerankResult::index).toList();
    }

    /**
     * 已评分但下标越界的条数（宿主自检：方言把下标映射错了就是数据损坏，
     * 越界意味着结果对不回自己的数组）。
     *
     * @param documentCount 候选文档篇数
     * @return 越界的条数（正常情况下是 0）
     */
    public int outOfRangeCount(int documentCount) {
        return (int) results.stream().filter(r -> r.index() >= documentCount).count();
    }

    /** 结果条数 + 首条（不打印全部分数：几十条分数进日志没人读）。 */
    @Override
    public String toString() {
        return "RerankResponse[results=" + results.size() + ", top=" + top().orElse(null) + "]";
    }
}