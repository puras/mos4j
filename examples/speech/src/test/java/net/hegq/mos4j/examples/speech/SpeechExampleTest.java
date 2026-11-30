package net.hegq.mos4j.examples.speech;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Artifact;
import net.hegq.mos4j.model.Source;
import net.hegq.mos4j.model.TaskStatus;
import net.hegq.mos4j.model.asr.Segment;
import net.hegq.mos4j.model.asr.Transcript;
import net.hegq.mos4j.model.asr.TranscribeModel;
import net.hegq.mos4j.model.file.Block;
import net.hegq.mos4j.model.file.FileHandle;
import net.hegq.mos4j.model.file.FileModel;
import net.hegq.mos4j.model.file.ParsedDocument;
import net.hegq.mos4j.model.speech.SpeechModel;
import net.hegq.mos4j.model.speech.SpeechRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 语音与文档示例的守护（不碰网络：替身模型真跑一遍宿主要做的那几步）。
 *
 * <p>宿主在这个示例里会写错的三处：产物落盘（路径谁定）、轮询（谁决定等多久）、
 * 解析结果的结构（页与块）。用例守这三点。
 */
class SpeechExampleTest {

    /** 固定字节的合成替身。 */
    private static class StubSpeech implements SpeechModel {
        @Override
        public String provider() {
            return "stub";
        }

        @Override
        public Artifact synthesize(SpeechRequest request, CancellationToken cancellation) {
            return new Artifact.InMemory(("audio:" + request.text()).getBytes(StandardCharsets.UTF_8),
                    "audio/mpeg", "hello.mp3");
        }
    }

    /** 固定文本的转写替身。 */
    private static class StubTranscribe implements TranscribeModel {
        @Override
        public String provider() {
            return "stub";
        }

        @Override
        public Transcript transcribe(Source source, CancellationToken cancellation) {
            return new Transcript("你好，MoS4J。", null,
                    List.of(new Segment(0.0, 1.2, "你好，MoS4J。")));
        }
    }

    /** 先跑一次、再成功的解析替身。 */
    private static class StubFile implements FileModel {
        private int refreshes;

        @Override
        public String provider() {
            return "stub";
        }

        @Override
        public FileHandle submit(Source source, CancellationToken cancellation) {
            return FileHandle.pending("task-1");
        }

        @Override
        public FileHandle refresh(FileHandle handle, CancellationToken cancellation) {
            refreshes++;
            if (refreshes == 1) {
                return FileHandle.running(handle.taskId());
            }
            return FileHandle.succeeded(handle.taskId(), new ParsedDocument(
                    List.of(new Block("line", "第一页第一行", 1),
                            new Block("table", "A\tB", 1)), null));
        }
    }

    @Test
    @DisplayName("合成：产物在内存，落盘位置由宿主决定")
    void artifactIsStoredWhereTheHostWants() throws Exception {
        Artifact audio = new StubSpeech().synthesize(
                new SpeechRequest("你好，MoS4J。", "alloy", "mp3"));

        Path saved = SpeechExample.saveArtifact(audio, workDir().resolve("out").resolve("hello.mp3"));

        assertTrue(Files.exists(saved), "宿主指定的路径就是落盘位置");
        assertArrayEquals("audio:你好，MoS4J。".getBytes(StandardCharsets.UTF_8),
                Files.readAllBytes(saved));
    }

    @Test
    @DisplayName("转写：分段原样带回，没有就不编")
    void transcriptKeepsSegments() {
        Transcript transcript = new StubTranscribe().transcribe(
                new Source.InMemory(new byte[]{1, 2, 3}, "audio/mpeg"), CancellationToken.none());

        assertEquals("你好，MoS4J。", transcript.text());
        assertEquals(1, SpeechExample.segmentsOf(transcript).size());
        assertEquals(1.2, SpeechExample.segmentsOf(transcript).get(0).endSeconds());
    }

    @Test
    @DisplayName("文件解析：提交后由宿主循环刷新，直到终态")
    void fileParsingIsDrivenByTheHost() {
        StubFile model = new StubFile();

        FileHandle handle = model.submit(new Source.InMemory(new byte[]{1}, "application/pdf"),
                CancellationToken.none());
        assertEquals(TaskStatus.PENDING, handle.status());

        FileHandle done = SpeechExample.awaitTerminal(model, handle, 5);

        assertEquals(TaskStatus.SUCCEEDED, done.status());
        assertNotNull(done.document());
        assertEquals(2, done.document().blocks().size());
        assertEquals(1, done.document().blocks().get(0).page());
        assertEquals("第一页第一行", done.document().text().split("\n")[0]);
    }

    @Test
    @DisplayName("轮询次数用完还没好就返回当前句柄（不谎报成功）")
    void pollingGivesUpWithoutFakingSuccess() {
        StubFile model = new StubFile();

        FileHandle handle = SpeechExample.awaitTerminal(
                model, FileHandle.pending("task-1"), 1);

        assertEquals(TaskStatus.RUNNING, handle.status());
        assertTrue(!handle.terminal());
    }

    /**
     * 临时目录：<b>不用 {@code @TempDir}</b>——执行环境的系统临时目录不可写，
     * 这里落在模块自己的 {@code target} 下。
     */
    private static Path workDir() {
        try {
            Path dir = Path.of("target", "test-work");
            Files.createDirectories(dir);
            return dir;
        } catch (IOException e) {
            throw new UncheckedIOException("准备测试目录失败", e);
        }
    }
}
