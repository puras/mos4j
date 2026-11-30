package net.hegq.mos4j.model.asr;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Model;
import net.hegq.mos4j.model.Source;

/**
 * 语音识别模型（kind = {@code ASR}）：音频 → 文本。
 *
 * <p><b>输入是 {@link Source} 而不是字符串</b>：音频是二进制，塞进消息体就是 base64
 * （内存翻倍 + 审计日志没法序列化）。{@link Source} 的三种形态对应三种投递方式：
 * 内存字节、宿主给的文件路径、宿主给的远端地址（后者不支持本地物化，见 {@link Source}）。
 *
 * <p><b>取消语义</b>：与其他族一致——协作式（见 {@link CancellationToken}）。
 * 实现必须在发请求前检查令牌（上传可能很大，上传途中被取消是常见场景）。
 */
public interface TranscribeModel extends Model {

    /**
     * 把一段音频转成文本。
     *
     * @param source       音频来源
     * @param cancellation 取消令牌
     * @return 转写结果（文本 + 可选分段 + 用量）
     * @throws net.hegq.mos4j.model.StatusError               服务端返回非 2xx（带状态码，供重试策略分类）
     * @throws net.hegq.mos4j.model.chat.EmptyResponseException 服务端回了空转写
     */
    Transcript transcribe(Source source, CancellationToken cancellation);

    /** 把一段音频转成文本（不带取消）。 */
    default Transcript transcribe(Source source) {
        return transcribe(source, CancellationToken.none());
    }
}
