package net.hegq.mos4j.examples.media;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Artifact;
import net.hegq.mos4j.model.ArtifactSink;
import net.hegq.mos4j.model.PollingPolicy;
import net.hegq.mos4j.model.TaskHandle;
import net.hegq.mos4j.model.TaskWatcher;
import net.hegq.mos4j.model.assembly.ImageModels;
import net.hegq.mos4j.model.assembly.ProviderConfig;
import net.hegq.mos4j.model.assembly.VideoModels;
import net.hegq.mos4j.model.image.ImageModel;
import net.hegq.mos4j.model.image.ImageRequest;
import net.hegq.mos4j.model.video.VideoModel;
import net.hegq.mos4j.model.video.VideoRequest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 图像与视频示例：讲清**异步任务**这一族的宿主口径。
 *
 * <p>四件宿主必须知道的事，示例都演示了：
 * <ol>
 *   <li><b>提交与刷新是同一个对象的两个动作</b>：{@code ImageModel} / {@code VideoModel}
 *       直接 {@code extends TaskPoller}——任务号与查询端点同源。</li>
 *   <li><b>轮询节奏归宿主</b>：框架只给「刷新一次」；{@link TaskWatcher} 是可选工具
 *       （退避、总超时在里面），但**默认不装**——{@link #waitFor} 展示宿主自己写循环的样子。</li>
 *   <li><b>产物落在哪由宿主决定</b>：框架只产 {@link Artifact.InMemory}，
 *       {@link ArtifactSink} 是宿主提供的 SPI（{@link #toTargetDir} 就是一个最简实现）。</li>
 *   <li><b>进度没取得就是 {@code null}</b>，不是 0（{@code refreshDetailed}）。</li>
 * </ol>
 */
public final class MediaExample {

    private MediaExample() {
    }

    /**
     * 主程序：跑一遍「提交图像 → 等 → 落盘 → 提交视频 → 等 → 落盘」。
     *
     * @param args 不用
     */
    static void main(String[] args) {
        ImageModel images = ImageModels.ofDashScope(MediaConfig.image());
        VideoModel videos = VideoModels.ofDashScope(MediaConfig.video());
        ArtifactSink sink = toTargetDir(MediaConfig.outputDir());

        TaskHandle image = images.submit(new ImageRequest("一只坐在窗台上的橘猫", "1024x1024"));
        image = waitFor(images, image, 60);
        System.out.println("[图像] " + image.status() + " 产物 " + image.artifacts().size());
        image.artifacts().forEach(artifact -> System.out.println("  落盘 → " + sink.store(artifact)));

        TaskHandle video = videos.submit(new VideoRequest("海浪拍打礁石", "1280x720", 5));
        video = waitFor(videos, video, 600);
        System.out.println("[视频] " + video.status() + " 产物 " + video.artifacts().size());
        video.artifacts().forEach(artifact -> System.out.println("  落盘 → " + sink.store(artifact)));
    }

    /**
     * 宿主自己的等待循环（不用 {@link TaskWatcher} 也可以——它是可选工具）。
     *
     * @param poller   刷新器（模型本身就是）
     * @param handle   当前句柄
     * @param seconds  最多等多少秒
     * @return 终态句柄（没等到就是当前句柄）
     */
    public static TaskHandle waitFor(net.hegq.mos4j.model.TaskPoller poller, TaskHandle handle,
                                     int seconds) {
        long deadline = System.nanoTime() + seconds * 1_000_000_000L;
        TaskHandle current = handle;
        long intervalMillis = 1000L;
        while (!current.terminal() && System.nanoTime() < deadline) {
            try {
                Thread.sleep(intervalMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new java.util.concurrent.CancellationException("等待被中断");
            }
            current = poller.refresh(current);
            intervalMillis = Math.min(intervalMillis * 2, 5000L);
        }
        return current;
    }

    /**
     * 用可选的轮询工具等（宿主显式调用才用；超时抛 {@code ModelTimeoutException}）。
     *
     * @param poller 刷新器
     * @param handle 当前句柄
     * @param policy 退避与总超时
     * @return 终态句柄
     */
    public static TaskHandle await(net.hegq.mos4j.model.TaskPoller poller, TaskHandle handle,
                                   PollingPolicy policy) {
        return TaskWatcher.poll(poller, handle, policy, CancellationToken.none());
    }

    /**
     * 最简的落盘策略：写进宿主指定的目录，文件名前缀由宿主决定。
     *
     * @param directory 目标目录
     * @return 产物 sink（宿主提供；框架不写盘）
     */
    public static ArtifactSink toTargetDir(Path directory) {
        return artifact -> {
            if (!(artifact instanceof Artifact.InMemory inMemory)) {
                return artifact;
            }
            String name = artifact.fileName() == null
                    ? "artifact-" + artifact.size() + ".bin"
                    : artifact.fileName();
            Path target = directory.resolve(name);
            try {
                Files.createDirectories(directory);
                Files.write(target, inMemory.content());
            } catch (IOException e) {
                throw new UncheckedIOException("llm: 产物落盘失败: " + target, e);
            }
            return Artifact.onDisk(target, artifact.mediaType());
        };
    }
}
