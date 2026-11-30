package net.hegq.mos4j.model.assembly;

import net.hegq.mos4j.model.ModelKind;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 方言 × kind 支持矩阵：<b>「哪家方言支持哪个 kind」的唯一真源</b>。
 *
 * <p><b>为什么需要一张显式的表</b>：方言与 kind 正交（{@code protocol.<方言>.<kind>}），
 * 但<b>并不是每一格都开适配器</b>——只做有真实需求、能真验证的格子。没有这张表，
 * 「Gemini × rerank」这种不存在的组合会一路装配成功，最后在运行时变成一个 404
 * 或者更糟：拿 chat 的密钥打了一个不认识的端点。有了它，装配期就 fail-closed 并<b>列出矩阵</b>。
 *
 * <p><b>为什么方言 id 是字符串而不是 {@link Protocol}</b>：{@code Protocol} 是「有 chat 面的方言」
 * 清单（SDK 门面与它一一对应）；{@code cohere} 只有 rerank 面（OpenAI 无官方 rerank 口径，
 * 而 Cohere 风格 {@code /rerank} 是事实标准：Jina / vLLM / 百炼均兼容），进枚举会让门面
 * 多出一个无解的 {@code defaultModel(COHERE)} 分支。所以：矩阵用字符串 id 登记
 * 全部方言，其中 chat 方言的 id 由 {@link Protocol#id()} 提供（同一份真源，不另抄一份）。
 *
 * <p><b>这张表改了要连带什么</b>：{@link Protocol} 的缺省模型名表（新开一格必须有缺省名）、
 * {@code docs/contract/API.md} 的矩阵小节、以及各族装配入口的 {@code of(...)}。
 */
public final class ModelSupport {

    /** Cohere 风格 rerank 方言的 id（Jina / vLLM / 百炼兼容 {@code /rerank}）。 */
    public static final String COHERE = "cohere";

    /** OpenAI 方言的 id（与 {@link Protocol#OPENAI#id()} 同一个值——矩阵与方言枚举共用一份真源）。 */
    public static final String OPENAI = "openai";

    /** 百炼原生方言的 id（{@code /api/v1/services/…} 与 {@code /api/v1/tasks/…} 异步任务线格式）。 */
    public static final String DASHSCOPE = "dashscope";

    /** Azure 文档智能方言的 id（{@code documents:analyze} + 响应头里的轮询地址）。 */
    public static final String AZURE_DOC = "azure-doc";

    /** 方言语义表（按 Chat 方言在前、非 chat 方言在后）。 */
    private static final Map<String, Set<ModelKind>> MATRIX = build();

    private ModelSupport() {
    }

    /** 全部方言 id（先 {@link Protocol#ids()}，再只提供非 chat kind 的方言）。 */
    public static Set<String> dialects() {
        return MATRIX.keySet();
    }

    /**
     * 某个方言支持的 kind（按 kind 枚举顺序）。
     *
     * @param dialectId 方言 id（如 {@code openai} / {@code cohere}）
     * @return 支持的 kind
     * @throws IllegalArgumentException 未知方言（fail-closed，列出已知方言）
     */
    public static Set<ModelKind> kinds(String dialectId) {
        return kindsOf(normalize(dialectId));
    }

    /** 某个 kind 由哪些方言提供（按矩阵顺序）。 */
    public static Set<String> dialects(ModelKind kind) {
        Set<String> result = new LinkedHashSet<>();
        if (kind != null) {
            MATRIX.forEach((dialect, kinds) -> {
                if (kinds.contains(kind)) {
                    result.add(dialect);
                }
            });
        }
        return java.util.Collections.unmodifiableSet(result);
    }

    /** 是否支持某个组合（未知方言 → {@code false}，不抛错——这里是纯查询）。 */
    public static boolean supports(String dialectId, ModelKind kind) {
        String dialect = normalize(dialectId);
        Set<ModelKind> kinds = MATRIX.get(dialect);
        return kinds != null && kind != null && kinds.contains(kind);
    }

    /**
     * 要求某个组合必须支持，否则 fail-closed。
     *
     * <p>装配入口在动手造模型之前调它：错在装配期报出来，比运行时打错端点便宜得多。
     *
     * @param dialectId 方言 id
     * @param kind      模型种类
     * @throws IllegalArgumentException 方言未知，或该方言不提供该 kind（错误里带整张矩阵）
     */
    public static void require(String dialectId, ModelKind kind) {
        String dialect = normalize(dialectId);
        if (!MATRIX.containsKey(dialect)) {
            throw new IllegalArgumentException("llm: 未知方言 \"" + dialectId + "\"（已知: "
                    + String.join(" / ", dialects()) + "）");
        }
        if (kind == null) {
            throw new IllegalArgumentException("llm: 方言 " + dialect + " 的装配要说明 kind");
        }
        if (!MATRIX.get(dialect).contains(kind)) {
            throw new IllegalArgumentException("llm: 方言 " + dialect + " 不提供 " + kind
                    + "（当前矩阵: " + matrix() + "）");
        }
    }

    /**
     * 整张矩阵的人读文本（报错与文档用）。
     *
     * @return 形如 {@code openai → [CHAT, EMBEDDING]；anthropic → [CHAT]；…}
     */
    public static String matrix() {
        StringBuilder text = new StringBuilder();
        MATRIX.forEach((dialect, kinds) -> {
            if (text.length() > 0) {
                text.append("；");
            }
            text.append(dialect).append(" → ").append(kinds);
        });
        return text.toString();
    }

    private static Set<ModelKind> kindsOf(String dialect) {
        Set<ModelKind> kinds = MATRIX.get(dialect);
        if (kinds == null) {
            throw new IllegalArgumentException("llm: 未知方言 \"" + dialect + "\"（已知: "
                    + String.join(" / ", dialects()) + "）");
        }
        return kinds;
    }

    /** 未知方言不在这里炸：查询要能回答「没有」，{@link #require} 才负责 fail-closed。 */
    private static String normalize(String dialectId) {
        return dialectId == null ? "" : dialectId.trim().toLowerCase(Locale.ROOT);
    }

    private static Map<String, Set<ModelKind>> build() {
        Map<String, Set<ModelKind>> matrix = new LinkedHashMap<>();
        for (Protocol protocol : Protocol.values()) {
            matrix.put(protocol.id(), protocol.kinds());
        }
        // 只有 rerank 面的方言：不进 Protocol（门面是「按协议装 chat 模型」），
        // 但矩阵里必须有一格，否则 Cohere 风格的宿主需求无处登记。
        matrix.put(COHERE, Set.of(ModelKind.RERANK));
        // 百炼原生方言：只有异步生成面（图像 / 视频）进了真实适配器，
        // chat 走百炼的 OpenAI 兼容模式（那是 openai 方言，不是这个）。
        matrix.put(DASHSCOPE, Set.of(ModelKind.IMAGE, ModelKind.VIDEO));
        // Azure 文档智能：只有版面解析面（页 / 行 / 表格）进了真实适配器。
        matrix.put(AZURE_DOC, Set.of(ModelKind.FILE));
        return java.util.Collections.unmodifiableMap(matrix);
    }
}