package net.hegq.mos4j.model.speech;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Artifact;
import net.hegq.mos4j.model.Model;

/**
 * 语音合成模型（kind = {@code SPEECH}，TTS）：文本 → 音频。
 *
 * <p><b>产物一律是 {@link Artifact.InMemory}</b>：音频可能不小，但落盘是宿主的权限边界
 * （沿用 T25.3 口径⑦）——框架给字节，宿主决定存不存、存哪。
 *
 * <p><b>没有流式方法</b>：各家 TTS 的「流式」形状不一样（OpenAI 兼容是
 * {@code stream_format=sse} 的事件流，有的方言直接吐二进制块）。与其在这里猜一个
 * 大家都对不上的签名，不如先把同步这一种做对；真要流式时再加
 * {@code synthesizeStream(…, BinaryStreamEmitter)}（那是另一个契约，不改这一个）。
 *
 * <p><b>取消语义</b>：与其他族一致——协作式（见 {@link CancellationToken}）。
 */
public interface SpeechModel extends Model {

    /**
     * 把文本合成为音频。
     *
     * @param request      请求（文本 + 音色 + 可选格式 / 语速）
     * @param cancellation 取消令牌
     * @return 音频产物（内存形态）
     * @throws net.hegq.mos4j.model.StatusError               服务端返回非 2xx（带状态码，供重试策略分类）
     * @throws net.hegq.mos4j.model.chat.EmptyResponseException 服务端回了空体
     */
    Artifact synthesize(SpeechRequest request, CancellationToken cancellation);

    /** 把文本合成为音频（不带取消）。 */
    default Artifact synthesize(SpeechRequest request) {
        return synthesize(request, CancellationToken.none());
    }
}
