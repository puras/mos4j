package net.hegq.mos4j.model.embedding;

import net.hegq.mos4j.model.Usage;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * 一次嵌入的响应：向量 + 用量 + 实际模型名。
 *
 * <p><b>为什么 {@code vectors} 是 {@code List} 而不是 {@code Map}</b>：顺序就是语义
 * （第 i 个向量对应第 i 段文本）。换成 {@code Map<Integer, float[]>} 或者
 * {@code Map<String, float[]>}（按文本做键）都会长出两种坑：同一段文本出现两次时键重复、
 * 迭代顺序不再等于请求顺序。顺序丢了就是静默错配——向量本身看不出对错。
 *
 * <p><b>维度为 0 是非法值</b>：「算出来是空向量」不是一种响应形态，是坏响应。
 * 方言层在<b>构造之前</b>就该把它翻成 {@code EmptyResponseException}（空响应是瞬时故障，
 * 值得重试）；这里再拒一次，是为了让「手搓响应」和「解析响应」都不能把坏值传下去。
 *
 * @param vectors 向量（顺序与请求一一对应；不可变副本，元素在构造时复制）
 * @param usage   用量（可空 = 服务端没报；不造空的 {@code EmbeddingUsage}——口径就一套）
 * @param model   服务端实际使用的模型名（可空 = 没报）
 */
public record EmbeddingResponse(List<float[]> vectors, Usage usage, String model) {

    /**
     * @param vectors 向量（可空 / 空表 / 含空向量 = 非法）
     * @param usage   用量（可空 = 未报）
     * @param model   模型名（空白按「没报」处理）
     */
    public EmbeddingResponse {
        if (vectors == null || vectors.isEmpty()) {
            throw new IllegalArgumentException("llm: 嵌入响应没有向量");
        }
        List<float[]> copied = new ArrayList<>(vectors.size());
        for (int i = 0; i < vectors.size(); i++) {
            float[] vector = vectors.get(i);
            if (vector == null) {
                throw new IllegalArgumentException("llm: 嵌入响应的第 " + i + " 个向量为 null");
            }
            if (vector.length == 0) {
                throw new IllegalArgumentException("llm: 嵌入响应的第 " + i + " 个向量维度为 0");
            }
            copied.add(vector.clone());
        }
        vectors = List.copyOf(copied);
        model = model == null || model.isBlank() ? null : model;
    }

    /** 向量个数。 */
    public int size() {
        return vectors.size();
    }

    /**
     * 第 {@code index} 个向量（副本：调用方改了不会污染响应）。
     *
     * @param index 下标
     * @return 向量副本
     */
    public float[] vector(int index) {
        return vectors.get(index).clone();
    }

    /** 向量维度（取第一个；空响应不可能存在，所以恒有值）。 */
    public int dimension() {
        return vectors.get(0).length;
    }

    /** 是否报回了用量。 */
    public boolean hasUsage() {
        return usage != null;
    }

    /**
     * 顺序 → 向量内容的相等性（{@code record} 对 {@code float[]} 默认走引用比较，
     * 两个内容相同的响应会被判成不等——这里按内容比）。
     */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof EmbeddingResponse that)) {
            return false;
        }
        if (vectors.size() != that.vectors.size()) {
            return false;
        }
        for (int i = 0; i < vectors.size(); i++) {
            if (!Arrays.equals(vectors.get(i), that.vectors.get(i))) {
                return false;
            }
        }
        return Objects.equals(usage, that.usage) && Objects.equals(model, that.model);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(usage, model);
        for (float[] vector : vectors) {
            result = 31 * result + Arrays.hashCode(vector);
        }
        return result;
    }

    /** 不打印向量内容（几百个浮点数进日志没有任何用处，还会淹掉有用信息）。 */
    @Override
    public String toString() {
        return "EmbeddingResponse[vectors=" + vectors.size()
                + " × " + (vectors.isEmpty() ? 0 : vectors.get(0).length) + " 维"
                + ", usage=" + usage
                + ", model=" + model + "]";
    }
}