package net.hegq.mos4j.model.protocol.dashscope;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Artifact;
import net.hegq.mos4j.model.StatusError;
import net.hegq.mos4j.model.TaskHandle;
import net.hegq.mos4j.model.TaskStatus;
import net.hegq.mos4j.model.image.ImageRequest;
import net.hegq.mos4j.model.protocol.dashscope.image.DashScopeImageModel;
import net.hegq.mos4j.model.support.FakeModelServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 百炼图像生成适配器的守护（对本地假服务，不出网）。
 *
 * <p><b>守的是四件事</b>：提交报文形状、状态映射（不猜）、产物取回（字节对不对）、
 * 失败原因（不能丢）。
 */
class DashScopeImageModelTest {

    private FakeModelServer server;
    private DashScopeImageModel model;

    @BeforeEach
    void setUp() throws IOException {
        server = new FakeModelServer();
        model = new DashScopeImageModel(
                DashScopeConnection.of("sk-test", server.baseUrl() + "/api"), "wan2.2-t2i-plus");
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    @DisplayName("提交：报文形状对（模型 / 提示词 / 尺寸），返回待处理句柄")
    void submitSendsTheExpectedBody() {
        server.enqueueJson("{\"output\":{\"task_id\":\"t-1\",\"task_status\":\"PENDING\"}}");
        TaskHandle handle = model.submit(new ImageRequest("一只戴帽子的猫", "1024x1024"),
                CancellationToken.none());
        assertEquals(TaskStatus.PENDING, handle.status());
        assertEquals("t-1", handle.taskId());
        String body = server.lastRequestBody();
        assertTrue(body.contains("\"model\":\"wan2.2-t2i-plus\""), body);
        assertTrue(body.contains("\"prompt\":\"一只戴帽子的猫\""), body);
        assertTrue(body.contains("\"size\":\"1024x1024\""), body);
        assertEquals("/v1/api/services/aigc/text2image/image-synthesis", server.lastPath());
        assertEquals("Bearer sk-test", server.lastAuthHeader());
    }

    @Test
    @DisplayName("提交：没给尺寸就不发尺寸（方言缺省）")
    void submitOmitsAbsentSize() {
        server.enqueueJson("{\"output\":{\"task_id\":\"t-2\",\"task_status\":\"PENDING\"}}");
        model.submit(new ImageRequest("只有提示词"), CancellationToken.none());
        assertTrue(!server.lastRequestBody().contains("size"), server.lastRequestBody());
    }

    @Test
    @DisplayName("轮询：执行中 → 成功，产物字节取回来")
    void refreshFollowsTheTaskLifecycle() {
        server.enqueueJson("{\"output\":{\"task_id\":\"t-1\",\"task_status\":\"RUNNING\"}}");
        TaskHandle running = model.refresh(TaskHandle.pending("t-1"));
        assertEquals(TaskStatus.RUNNING, running.status());
        assertTrue(running.artifacts().isEmpty());
        assertEquals("/v1/api/tasks/t-1", server.lastPath(), "轮询走任务端点");

        server.enqueueJson("{\"output\":{\"task_id\":\"t-1\",\"task_status\":\"SUCCEEDED\","
                + "\"results\":[{\"url\":\"" + server.baseUrl() + "/out.png\"}]}}");
        server.enqueueBytes(new byte[]{(byte) 0x89, 'P', 'N', 'G'}, "image/png");
        TaskHandle done = model.refresh(TaskHandle.pending("t-1"));
        assertEquals(TaskStatus.SUCCEEDED, done.status());
        assertEquals(1, done.artifacts().size());
        Artifact artifact = done.artifacts().get(0);
        assertEquals("image/png", artifact.mediaType());
        assertArrayEquals(new byte[]{(byte) 0x89, 'P', 'N', 'G'},
                ((Artifact.InMemory) artifact).content());
        assertEquals("/v1/out.png", server.lastPath(), "产物从远端地址取回");
    }

    @Test
    @DisplayName("失败：状态与原因都要有")
    void failureCarriesReason() {
        server.enqueueJson("{\"output\":{\"task_id\":\"t-1\",\"task_status\":\"FAILED\","
                + "\"results\":[{\"code\":\"InvalidParameter\",\"message\":\"提示词含敏感词\"}]}}");
        TaskHandle failed = model.refresh(TaskHandle.pending("t-1"));
        assertEquals(TaskStatus.FAILED, failed.status());
        assertTrue(failed.errorMessage().contains("InvalidParameter"), failed.errorMessage());
        assertTrue(failed.errorMessage().contains("提示词含敏感词"), failed.errorMessage());
    }

    @Test
    @DisplayName("不认识的status 落到 UNKNOWN（不猜成功也不猜失败）")
    void unknownStatusIsNotGuessed() {
        server.enqueueJson("{\"output\":{\"task_id\":\"t-1\",\"task_status\":\"WEIRD_NEW_STATE\"}}");
        TaskHandle handle = model.refresh(TaskHandle.pending("t-1"));
        assertEquals(TaskStatus.UNKNOWN, handle.status());
        assertTrue(!handle.terminal(), "UNKNOWN 不是终态");
    }

    @Test
    @DisplayName("服务端报错：状态码穿透成 StatusError")
    void httpFailureBecomesStatusError() {
        server.enqueueStatus(429, "{\"code\":\"Throttling\",\"message\":\"请求太频繁\"}");
        StatusError error = assertThrows(StatusError.class,
                () -> model.submit(new ImageRequest("猫"), CancellationToken.none()));
        assertEquals(429, error.statusCode());
        assertTrue(error.getMessage().contains("请求太频繁"), error.getMessage());
    }

    @Test
    @DisplayName("提交返回体没有 task_id：当场报错（不能给一个空句柄）")
    void submitWithoutTaskIdFailsClosed() {
        server.enqueueJson("{\"output\":{}}");
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> model.submit(new ImageRequest("猫"), CancellationToken.none()));
        assertTrue(error.getMessage().contains("task_id"), error.getMessage());
    }

    @Test
    @DisplayName("模型名不能为空（装配期就报错）")
    void modelNameIsRequired() {
        assertThrows(IllegalArgumentException.class,
                () -> new DashScopeImageModel(DashScopeConnection.of("sk", null), " "));
    }

    @Test
    @DisplayName("密钥不进日志")
    void connectionDoesNotEchoKey() {
        String text = DashScopeConnection.of("sk-secret", null).toString();
        assertTrue(!text.contains("sk-secret"), text);
        assertTrue(text.contains("***"), text);
    }

    @Test
    @DisplayName("产物文件名从远端地址取（去掉查询串）")
    void fileNameIgnoresQueryString() {
        assertEquals("out.png", DashScopeTaskClient.fileNameOf(
                "https://oss.example.com/out.png?Expires=1&Signature=abc"));
        assertEquals("image/jpeg", DashScopeTaskClient.mediaTypeOf("a.JPEG"));
        assertEquals("video/mp4", DashScopeTaskClient.mediaTypeOf("a.mp4"));
    }

    @Test
    @DisplayName("提示词为空直接拒绝（不然生成的是噪声）")
    void emptyPromptIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new ImageRequest("  "));
        assertThrows(IllegalArgumentException.class, () -> new ImageRequest(null));
    }

    @Test
    @DisplayName("报文用 UTF-8 写中文提示词")
    void chinesePromptSurvives() {
        server.enqueueJson("{\"output\":{\"task_id\":\"t-1\",\"task_status\":\"PENDING\"}}");
        model.submit(new ImageRequest("水墨风格的山水"), CancellationToken.none());
        assertTrue(server.lastRequestBody().contains("水墨风格的山水"),
                new String(server.lastRequestBytes(), StandardCharsets.UTF_8));
    }
}
