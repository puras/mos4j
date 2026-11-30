package net.hegq.mos4j.model.protocol.dashscope;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Artifact;
import net.hegq.mos4j.model.TaskHandle;
import net.hegq.mos4j.model.TaskStatus;
import net.hegq.mos4j.model.protocol.dashscope.video.DashScopeVideoModel;
import net.hegq.mos4j.model.support.FakeModelServer;
import net.hegq.mos4j.model.video.VideoRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 百炼视频生成适配器的守护（对本地假服务，不出网）。
 *
 * <p>视频与图像走同一条任务协议，差别在业务路径与参数（时长）。
 */
class DashScopeVideoModelTest {

    private FakeModelServer server;
    private DashScopeVideoModel model;

    @BeforeEach
    void setUp() throws IOException {
        server = new FakeModelServer();
        model = new DashScopeVideoModel(
                DashScopeConnection.of("sk-test", server.baseUrl() + "/api"), "wan2.6-t2v");
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    @DisplayName("提交：路径与参数对（尺寸 / 时长）")
    void submitSendsTheExpectedBody() {
        server.enqueueJson("{\"output\":{\"task_id\":\"v-1\",\"task_status\":\"PENDING\"}}");
        TaskHandle handle = model.submit(new VideoRequest("一只猫在跑", "1280x720", 5),
                CancellationToken.none());
        assertEquals(TaskStatus.PENDING, handle.status());
        assertEquals("v-1", handle.taskId());
        String body = server.lastRequestBody();
        assertTrue(body.contains("\"model\":\"wan2.6-t2v\""), body);
        assertTrue(body.contains("\"prompt\":\"一只猫在跑\""), body);
        assertTrue(body.contains("\"size\":\"1280x720\""), body);
        assertTrue(body.contains("\"duration\":5"), body);
        assertEquals("/v1/api/services/aigc/video-generation/video-synthesis", server.lastPath());
    }

    @Test
    @DisplayName("轮询成功：视频产物字节取回来（媒体类型按扩展名）")
    void refreshDownloadsTheVideo() {
        server.enqueueJson("{\"output\":{\"task_id\":\"v-1\",\"task_status\":\"SUCCEEDED\","
                + "\"results\":[{\"url\":\"" + server.baseUrl() + "/clip.mp4\"}]}}");
        server.enqueueBytes(new byte[]{0, 0, 0, 0x18, 'f', 't', 'y', 'p'}, "video/mp4");
        TaskHandle done = model.refresh(TaskHandle.pending("v-1"));
        assertEquals(TaskStatus.SUCCEEDED, done.status());
        Artifact artifact = done.artifacts().get(0);
        assertEquals("video/mp4", artifact.mediaType());
        assertEquals("clip.mp4", artifact.fileName());
        assertEquals(8, artifact.size());
    }

    @Test
    @DisplayName("时长必须为正数")
    void durationMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> new VideoRequest("猫", null, 0));
        assertThrows(IllegalArgumentException.class, () -> new VideoRequest("猫", null, -3));
    }
}
