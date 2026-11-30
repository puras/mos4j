package net.hegq.mos4j.model.catalog;

import net.hegq.mos4j.model.Model;
import net.hegq.mos4j.model.ModelKind;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 按 kind 分表的注册表集合：{@link ModelKind} → 一张 {@link ModelRegistry}。
 *
 * <p><b>为什么要有它</b>：一个提供方（{@code openai} / {@code cohere}）往往同时提供多个
 * kind 的模型。宿主从配置里读出「provider = openai」之后，需要按 kind 各取一张表；
 * 没有这层，每加一个 kind 就得在宿主的装配代码里多一个字段、多一条 if。
 *
 * <p><b>但跨表一次只能拿 {@link Model}</b>：{@link #create(ModelKind, String, Map)} 返回
 * 的是 {@code Model}——不是 {@code Object}，也不是「万能句柄」。要具体类型，就按 kind
 * 取回那张<b>有类型</b>的表（{@link #registry(ModelKind, Class)}），由编译期保证。
 * 这样既没有「大表 {@code create → Object}」，也不需要在调用方写 {@code instanceof} 链。
 *
 * <p><b>类型是登记时校验的</b>：{@link #put} 记下这张表产出的类型，之后
 * {@link #registry(ModelKind, Class)} 对不上就 fail-closed——「以为拿的是 embedding 表、
 * 其实拿到 chat 表」这种事必须在取表的那一刻就炸，而不是在强转处。
 *
 * <p><b>缺 kind 也是 fail-closed</b>：取一张没装过的表 → 报错并列出已装的 kind
 * （「没有就当作没有」比「静默给一张空表、运行时才发现 0 个提供方」好）。
 */
public final class ModelRegistries {

    /** 一张表 + 它产出的类型（类型用于取表时的校验）。 */
    private record Entry<T>(Class<T> type, ModelRegistry<T> registry) {
    }

    private final Map<ModelKind, Entry<?>> byKind = new ConcurrentHashMap<>();

    /**
     * 装一张表。
     *
     * @param kind     模型种类
     * @param type     这张表产出的模型类型（如 {@code ChatModel.class}）
     * @param registry 注册表
     * @param <T>      模型类型
     * @throws IllegalArgumentException kind / type / registry 为空，或 type 不是 {@link Model} 的子类型
     */
    public <T> void put(ModelKind kind, Class<T> type, ModelRegistry<T> registry) {
        if (kind == null) {
            throw new IllegalArgumentException("llm: 注册表没有 kind");
        }
        if (type == null) {
            throw new IllegalArgumentException("llm: " + kind + " 的注册表没有报出模型类型");
        }
        if (registry == null) {
            throw new IllegalArgumentException("llm: " + kind + " 的注册表为空");
        }
        if (!Model.class.isAssignableFrom(type)) {
            // 跨表只返回 Model：表里装的类型不是 Model 的话，跨表取模型就没法给出统一面。
            throw new IllegalArgumentException(
                    "llm: " + kind + " 的模型类型 " + type.getName() + " 不是 Model 的子类型");
        }
        byKind.put(kind, new Entry<>(type, registry));
    }

    /**
     * 取一张表（带类型校验）。
     *
     * @param kind 模型种类
     * @param type 期望的模型类型（如 {@code EmbeddingModel.class}）
     * @param <T>  模型类型
     * @return 注册表
     * @throws IllegalArgumentException 该 kind 没装表，或装的是别的类型（fail-closed）
     */
    public <T> ModelRegistry<T> registry(ModelKind kind, Class<T> type) {
        Entry<?> entry = entry(kind);
        if (type != null && !type.equals(entry.type())) {
            throw new IllegalArgumentException("llm: " + kind + " 的注册表产出 "
                    + entry.type().getName() + "，不是 " + type.getName());
        }
        return cast(entry.registry());
    }

    /**
     * 取一张表（不校验类型——调用方只要「能按名字创建」时用）。
     *
     * @param kind 模型种类
     * @return 注册表（泛型已擦除，装着什么由 {@link #registry(ModelKind, Class)} 可知）
     * @throws IllegalArgumentException 该 kind 没装表（fail-closed）
     */
    public ModelRegistry<?> registry(ModelKind kind) {
        return entry(kind).registry();
    }

    /**
     * 按 kind + 提供方名字创建一个裸模型（跨表只能拿 {@link Model}）。
     *
     * @param kind   模型种类
     * @param name   提供方名字
     * @param config 配置（可空 = 空配置）
     * @return 裸模型
     * @throws IllegalArgumentException kind / 名字未注册（fail-closed）
     * @throws Exception                工厂装配失败
     */
    public Model create(ModelKind kind, String name, Map<String, String> config) throws Exception {
        ModelRegistry<?> registry = entry(kind).registry();
        Object created = registry.create(name, config);
        return (Model) created;
    }

    /** 已装表的 kind（按枚举顺序）。 */
    public List<ModelKind> kinds() {
        List<ModelKind> present = new ArrayList<>();
        for (ModelKind kind : ModelKind.values()) {
            if (byKind.containsKey(kind)) {
                present.add(kind);
            }
        }
        return List.copyOf(present);
    }

    /** 是否装了某个 kind 的表。 */
    public boolean contains(ModelKind kind) {
        return kind != null && byKind.containsKey(kind);
    }

    /** 已装表的 kind 数量。 */
    public int size() {
        return byKind.size();
    }

    /**
     * 各 kind 的提供方名字（便于日志 / Describe 一次说清「这家能干什么」）。
     *
     * @return kind → 名字列表（按枚举顺序）
     */
    public Map<ModelKind, List<String>> names() {
        Map<ModelKind, List<String>> result = new LinkedHashMap<>();
        for (ModelKind kind : ModelKind.values()) {
            Entry<?> entry = byKind.get(kind);
            if (entry != null) {
                result.put(kind, entry.registry().names());
            }
        }
        return Map.copyOf(result);
    }

    private Entry<?> entry(ModelKind kind) {
        if (kind == null) {
            throw new IllegalArgumentException("llm: 注册表没有 kind");
        }
        Entry<?> entry = byKind.get(kind);
        if (entry == null) {
            throw new IllegalArgumentException("llm: 没有装 " + kind + " 的注册表（已装: "
                    + kinds() + "）");
        }
        return entry;
    }

    @SuppressWarnings("unchecked")
    private static <T> ModelRegistry<T> cast(ModelRegistry<?> registry) {
        // 安全性由 put 时的 type 校验保证：同一 kind 只有一张表，取表时必须报同一个 type。
        return (ModelRegistry<T>) registry;
    }
}