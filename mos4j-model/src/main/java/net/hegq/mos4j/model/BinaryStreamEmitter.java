package net.hegq.mos4j.model;

/**
 * 二进制增量出口（TTS 的音频块、文件解析的分页内容走它）。
 *
 * <p><b>为什么不复用 {@code chat.StreamChunk}</b>：那个是 {@code String delta}——
 * 文本增量。音频块是字节，转成字符串再转回去只会平白多一份内存与一次编码
 * （PCM 转 Base64 再解回来，延迟与体积都翻倍）。
 *
 * <p><b>背压归宿主</b>：{@link #emit(byte[])} 是同步调用——宿主处理慢，
 * 方言层就在那里等着。这是有意的：把「慢的时候怎么办」这个决定交回给宿主，
 * 框架不替它攒队列（攒了就等于框架替宿主决定了内存上限）。
 *
 * <p><b>取消语义</b>：与其它族一致——协作式（见 {@link net.hegq.mos4j.core.CancellationToken}）。
 * 实现必须在每次 {@code emit} 之前检查令牌。
 */
@FunctionalInterface
public interface BinaryStreamEmitter {

    /**
     * 吐一块二进制增量。
     *
     * @param chunk 增量字节（实现方不应修改它；方言层传出的数组是它自己的）
     */
    void emit(byte[] chunk);
}
