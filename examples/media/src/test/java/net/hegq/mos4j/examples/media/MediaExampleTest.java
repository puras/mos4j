package net.hegq.mos4j.examples.media;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Artifact;
import net.hegq.mos4j.model.PollingPolicy;
import net.hegq.mos4j.model.TaskHandle;
import net.hegq.mos4j.model.TaskStatus;
import net.hegq.mos4j.model.TaskUpdate;
import net.hegq.mos4j.model.TaskWatcher;
import net.hegq.mos4j.model.image.ImageModel;
import net.hegq.mos4j.model.image.ImageRequest;
import net.hegq.mos4j.model.video.VideoModel;
import net.hegq.mos4j.model.video.VideoRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 图像与视频示例的守护（不碰网络：替身模型真跑一遍宿主要做的那几步）。
 *
 * <p>宿主在这个示例里会写错的三处：产物落盘（谁决定路径）、轮询（谁决定等多久）、
 * 进度（没取得就别写 0）。用例守这三点。
 */
class MediaExampleTest {

    /** 两次刷新后才成功的图像替身。 */
    private static class StubImage implements ImageModel {
        private int refreshes;

        @Override
        public String provider() {
            return "stub";
        }

        @Override
        public TaskHandle submit(ImageRequest request, CancellationToken cancellation) {
            return TaskHandle.pending("img-1");
        }

        @Override
        public TaskHandle refresh(TaskHandle handle) {
            refreshes++;
            if (refreshes < 2) {
                return TaskHandle.running(handle.taskId());
            }
            return TaskHandle.succeeded(handle.taskId(), List.of(
                    new Artifact.InMemory("PNG".getBytes(StandardCharsets.UTF_8),
                            "image/png", "cat.png")));
        }
    }

    /** 一直失败的视频替身（失败必带原因）。 */
    private static class StubVideo implements VideoModel {
        @Override
        public String provider() {
            return "stub";
        }

        @Override
        public TaskHandle submit(VideoRequest request, CancellationToken cancellation) {
            return TaskHandle.pending("vid-1");
        }

        @Override
        public TaskHandle refresh(TaskHandle handle) {
            return TaskHandle.failed(handle.taskId(), "内容审核没过");
        }
    }

    @Test
    @DisplayName("图像：提交 → 等 → 产物落到宿主指定的目录")
    void imageArtifactLandsWhereTheHostWants() throws Exception {
        StubImage model = new StubImage();

        TaskHandle handle = model.submit(new ImageRequest("橘猫", "1024x1024"),
                CancellationToken.none());
        handle = MediaExample.waitFor(model, handle, 5);

        assertEquals(TaskStatus.SUCCEEDED, handle.status());
        Artifact stored = MediaExample.toTargetDir(workDir()).store(handle.artifacts().get(0));
        assertTrue(stored instanceof Artifact.OnDisk, "落盘之后是 OnDisk");
        Path storedPath = Path.of(((Artifact.OnDisk) stored).location());
        assertTrue(Files.exists(storedPath), "文件真的在那儿");
        assertEquals(3, stored.size());
    }

    @Test
    @DisplayName("视频：失败带原因，不谎报成功")
    void failureCarriesTheReason() {
        StubVideo model = new StubVideo();

        TaskHandle handle = model.submit(new VideoRequest("海浪", "1280x720", 5),
                CancellationToken.none());
        handle = MediaExample.waitFor(model, handle, 5);

        assertEquals(TaskStatus.FAILED, handle.status());
        assertEquals("内容审核没过", handle.errorMessage());
    }

    @Test
    @DisplayName("轮询工具：等到终态就返回，不多转一圈")
    void watcherReturnsOnTerminalState() {
        StubImage model = new StubImage();

        TaskHandle handle = MediaExample.await(model, TaskHandle.pending("img-1"),
                new PollingPolicy(Duration.ofMillis(1), Duration.ofMillis(5), 1.0,
                        Duration.ofSeconds(5)));

        assertEquals(TaskStatus.SUCCEEDED, handle.status());
    }

    @Test
    @DisplayName("轮询工具：总超时抛超时异常（不是返回一个失败句柄）")
    void watcherTimesOutInsteadOfFakingFailure() {
        StubImage model = new StubImage() {
            @Override
            public TaskHandle refresh(TaskHandle handle) {
                return TaskHandle.running(handle.taskId());
            }
        };

        assertThrows(net.hegq.mos4j.model.ModelTimeoutException.class,
                () -> MediaExample.await(model, TaskHandle.pending("img-1"),
                        new PollingPolicy(Duration.ofMillis(1), Duration.ofMillis(5), 1.0,
                                Duration.ofMillis(50))));
    }

    @Test
    @DisplayName("进度没取得就是 null，不是 0")
    void missingProgressIsNullNotZero() {
        StubImage model = new StubImage();

        TaskUpdate update = model.refreshDetailed(TaskHandle.pending("img-1"));

        assertNotNull(update);
        assertNull(update.progressPercent(), "0 会冒充「刚开始」");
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
