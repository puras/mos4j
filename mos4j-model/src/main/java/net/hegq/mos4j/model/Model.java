package net.hegq.mos4j.model;

/**
 * 模型的最小公共面：<b>只有一问</b>——「跟谁说话」。
 *
 * <p><b>为什么薄到只剩一个方法</b>：各族模型的契约形状完全不同（chat 是「请求 ⇄ 响应」、
 * embedding 是一次 JSON、图像是异步任务、TTS 出二进制）。硬凑一个「共同接口」只能退化成
 * {@code Object call(Object)}——类型安全没了，所有调用方都在强转。真正跨族共通的只有
 * 「这个模型属于哪家提供方」：Describe 快照、日志、目录、注册表都要报它。
 *
 * <p><b>为什么不放 {@code capabilities()}</b>：能力位是 <b>chat 协议内部</b>的概念
 * （函数调用 / 流式 / 结构化输出 / 多模态 / 推理，见 {@code chat.Capability}）。搬到这里
 * 就等于宣称「embedding 也支持 STREAMING」——一个永远不会成立的事实。能力留在 chat，
 * 种类由 {@link ModelKind} 表达。
 *
 * <p><b>方法数是有守护的</b>：本接口只允许有 {@link #provider()} 一个抽象/缺省方法，
 * 往这里加第二样东西会让「薄」失效（回归用例：
 * {@code net.hegq.mos4j.model.ModelContractTest}）。
 */
public interface Model {

    /**
     * 提供方 id（缺省 = 实现类名）。
     *
     * <p><b>为什么报它而不是报类名</b>：Describe 快照要回答「跟谁说话」，
     * 不是「哪个类」——套了装饰器（重试 / 超时 / 观测）之后类名会变，提供方不会。
     * 标准方言模型报协议 id（{@code openai} / {@code anthropic} / {@code gemini} /
     * {@code cohere}），与注册表名字、配置文件里的 {@code provider} 值同源。
     *
     * <p>宿主自带的模型没有协议概念，缺省报自己的类名（如实说明，不假装是哪家）。
     */
    default String provider() {
        return getClass().getSimpleName();
    }
}