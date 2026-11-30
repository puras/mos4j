package net.hegq.mos4j.examples.speech;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Artifact;
import net.hegq.mos4j.model.Source;
import net.hegq.mos4j.model.TaskStatus;
import net.hegq.mos4j.model.asr.Segment;
import net.hegq.mos4j.model.asr.Transcript;
import net.hegq.mos4j.model.assembly.FileModels;
import net.hegq.mos4j.model.assembly.ProviderConfig;
import net.hegq.mos4j.model.assembly.SpeechModels;
import net.hegq.mos4j.model.assembly.TranscribeModels;
import net.hegq.mos4j.model.file.Block;
import net.hegq.mos4j.model.file.FileHandle;
import net.hegq.mos4j.model.file.FileModel;
import net.hegq.mos4j.model.speech.SpeechModel;
import net.hegq.mos4j.model.speech.SpeechRequest;
import net.hegq.mos4j.model.asr.TranscribeModel;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 语音与文档示例：讲清「**字节进、字节出**」这一族的口径。
 *
 * <p>三件宿主必须知道的事，示例都演示了：
 * <ol>
 *   <li><b>产物在内存，落盘是宿主的决定</b>：框架只给 {@link Artifact.InMemory}，
 *       写不写、写哪、叫什么名字，都是宿主的事（{@link #saveArtifact}）。</li>
 *   <li><b>上传是 multipart，字节原样传</b>：{@link Source} 三形态（内存 / 路径 / 地址），
 *       框架不替宿主读文件系统，也不替宿主下载远端文件。</li>
 *   <li><b>文件解析是异步的</b>：{@link FileModel} 只给「提交」与「刷新一次」，
 *       退避与总超时归宿主（{@link #awaitTerminal} 就是宿主自己的循环）。</li>
 * </ol>
 */
public final class SpeechExample {

    private SpeechExample() {
    }

    /**
     * 主程序：跑一遍「合成语音 → 落盘 → 转写回来 → 解析文档」。
     *
     * @param args 不用
     */
    static void main(String[] args) {
        SpeechModel speech = SpeechModels.ofOpenAI(SpeechConfig.speech());
        TranscribeModel transcribe = TranscribeModels.ofOpenAI(SpeechConfig.transcribe());
        FileModel files = FileModels.of("azure-doc", SpeechConfig.document());

        Artifact audio = speech.synthesize(new SpeechRequest("你好，MoS4J。", "alloy", "mp3"));
        Path saved = saveArtifact(audio, SpeechConfig.outputDir().resolve("hello.mp3"));
        System.out.println("[合成] " + audio.mediaType() + " " + audio.size() + " 字节 → " + saved);

        Transcript transcript = transcribe.transcribe(new Source.OnPath(saved, "audio/mpeg"));
        System.out.println("[转写] " + transcript.text());

        FileHandle handle = files.submit(new Source.OnPath(saved, "application/octet-stream"));
        handle = awaitTerminal(files, handle, 30);
        if (handle.status() == TaskStatus.SUCCEEDED && handle.document() != null) {
            for (Block block : handle.document().blocks()) {
                System.out.println("[解析] 第 " + block.page() + " 页 " + block.type()
                        + "：" + block.text());
            }
        } else {
            System.out.println("[解析] 未完成：" + handle.status() + " " + handle.errorMessage());
        }
    }

    /**
     * 把产物写到宿主指定的位置（框架不替宿主写盘）。
     *
     * @param artifact 产物（内存里的字节）
     * @param target   宿主自己决定的目标路径
     * @return 落盘后的路径
     */
    public static Path saveArtifact(Artifact artifact, Path target) {
        if (artifact == null) {
            throw new IllegalArgumentException("llm: 没有产物");
        }
        if (!(artifact instanceof Artifact.InMemory inMemory)) {
            return Path.of(artifact.toString());
        }
        try {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(target, inMemory.content());
            return target;
        } catch (IOException e) {
            throw new UncheckedIOException("llm: 产物落盘失败: " + target, e);
        }
    }

    /**
     * 宿主的轮询循环：提交之后自己决定「等多久、查几次」。
     *
     * <p>框架只给「刷新一次」——退避、总超时、要不要放弃，都是宿主的事。
     *
     * @param model    文件解析模型
     * @param handle   当前句柄
     * @param attempts 最多查几次
     * @return 终态句柄（还没到终态就返回当前句柄）
     */
    public static FileHandle awaitTerminal(FileModel model, FileHandle handle, int attempts) {
        FileHandle current = handle;
        for (int i = 0; i < attempts && !current.terminal(); i++) {
            current = model.refresh(current, CancellationToken.none());
        }
        return current;
    }

    /** 转写结果里的分段（没有时间戳就是空列表，不编时间戳）。 */
    public static List<Segment> segmentsOf(Transcript transcript) {
        return transcript == null ? List.of() : transcript.segments();
    }
}
