package net.hegq.mos4j.examples.realtime;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.assembly.ProviderConfig;
import net.hegq.mos4j.model.assembly.RealtimeModels;
import net.hegq.mos4j.model.realtime.AudioFormat;
import net.hegq.mos4j.model.realtime.RealtimeEvent;
import net.hegq.mos4j.model.realtime.RealtimeModel;
import net.hegq.mos4j.model.realtime.RealtimeOptions;
import net.hegq.mos4j.model.realtime.RealtimeSession;

import java.io.IOException;
import java.time.Duration;

/**
 * 实时双向示例：讲清**常开会话**这一族的宿主口径。
 *
 * <p>四件宿主必须知道的事，示例都演示了：
 * <ol>
 *   <li><b>会话是常开的</b>：{@link RealtimeSession} 有 {@code send} / {@code receive} /
 *       {@code close}，没有「一次请求一次响应」那套（{@code Request} / {@code Response}）。</li>
 *   <li><b>不装重试与缓存装饰器</b>：重发一半的对话比失败更糟。Realtime 会话上没有任何装饰器。</li>
 *   <li><b>超时是正常情况</b>：{@code receive(timeout)} 返回 {@code null} 表示这段时间没消息，
 *       不是异常——宿主常在循环里等。</li>
 *   <li><b>不认识的事件不丢</b>：服务端发来没见过的事件，原样以 {@link RealtimeEvent.Raw}
 *       交给宿主。</li>
 * </ol>
 */
public final class RealtimeExample {

    private RealtimeExample() {
    }

    /**
     * 主程序：连上去 → 发一句话 → 收到回答 → 关闭。
     *
     * @param args 不用
     */
    static void main(String[] args) throws IOException {
        RealtimeModel model = RealtimeModels.ofOpenAI(RealtimeConfig.realtime());
        RealtimeOptions options = new RealtimeOptions(null, "alloy", "你是一个简洁的助手。",
                new AudioFormat(24000, 1, 16), new AudioFormat(24000, 1, 16));

        try (RealtimeSession session = model.open(options, CancellationToken.none())) {
            session.send(new RealtimeEvent.TextInput("你好，请用一句话自我介绍。"));

            while (true) {
                RealtimeEvent event = session.receive(Duration.ofSeconds(5));
                if (event == null) {
                    System.out.println("[实时] 这段时间没有新消息（不是错误）");
                    break;
                }
                if (event instanceof RealtimeEvent.TextOutput text) {
                    System.out.println("[实时] " + text.text()
                            + (text.complete() ? "（说完）" : "（说到一半）"));
                } else if (event instanceof RealtimeEvent.AudioOutput audio) {
                    System.out.println("[实时] 音频增量 " + audio.pcm().length + " 字节");
                } else if (event instanceof RealtimeEvent.Failure failure) {
                    System.out.println("[实时] 服务端报错：" + failure.message());
                    break;
                } else if (event instanceof RealtimeEvent.Raw raw) {
                    System.out.println("[实时] 不认识的事件，原样透传：" + raw.json());
                } else {
                    System.out.println("[实时] " + event);
                }
            }
        }
    }

    /**
     * 连接配置（OpenAI Realtime 方言）。
     *
     * @return 连接配置
     */
    public static ProviderConfig config() {
        return RealtimeConfig.realtime();
    }
}
