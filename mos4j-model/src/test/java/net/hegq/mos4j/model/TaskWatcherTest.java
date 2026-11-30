package net.hegq.mos4j.model;

import net.hegq.mos4j.core.CancellationToken;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 轮询工具的守护。
 *
 * <p><b>这里守的是几条容易搞反的口径</b>：UNKNOWN 不是终态、失败必须带原因、
 * 超时要抛而不是装作还在跑、取消要真的停。
 */
class TaskWatcherTest {

    /** 假的刷新器：按脚本给状态。 */
    private static final class ScriptedPoller implements TaskPoller {
        private final List<TaskStatus> statuses;
        private final AtomicInteger calls = new AtomicInteger();

        private ScriptedPoller(TaskStatus... statuses) {
            this.statuses = List.of(statuses);
        }

        @Override
        public TaskHandle refresh(TaskHandle handle) {
            int index = calls.getAndIncrement();
            TaskStatus status = index < statuses.size()
                    ? statuses.get(index)
                    : statuses.get(statuses.size() - 1);
            return switch (status) {
                case SUCCEEDED -> TaskHandle.succeeded(handle.taskId(),
                        List.of(new Artifact.InMemory(new byte[]{1, 2, 3}, "image/png", "a.png")));
                case FAILED -> TaskHandle.failed(handle.taskId(), "配额不足");
                case CANCELED -> TaskHandle.canceled(handle.taskId());
                default -> new TaskHandle(handle.taskId(), status, List.of(), null);
            };
        }
    }

    @Test
    @DisplayName("轮询到成功：拿到终态句柄")
    void pollsUntilTerminal() {
        TaskHandle result = TaskWatcher.poll(new ScriptedPoller(TaskStatus.RUNNING, TaskStatus.SUCCEEDED),
                TaskHandle.pending("t-1"), fastPolicy(), CancellationToken.none());
        assertEquals(TaskStatus.SUCCEEDED, result.status());
        assertEquals(1, result.artifacts().size());
        assertTrue(result.primaryArtifact().isPresent());
    }

    @Test
    @DisplayName("UNKNOWN 不是终态：继续轮询，不当成成功也不当成失败")
    void unknownIsNotTerminal() {
        ScriptedPoller poller = new ScriptedPoller(TaskStatus.UNKNOWN, TaskStatus.UNKNOWN,
                TaskStatus.SUCCEEDED);
        TaskHandle result = TaskWatcher.poll(poller, TaskHandle.pending("t-1"), fastPolicy(),
                CancellationToken.none());
        assertEquals(TaskStatus.SUCCEEDED, result.status());
        assertEquals(3, poller.calls.get(), "UNKNOWN 要继续查，不能提前收工");
    }

    @Test
    @DisplayName("失败终态带原因返回")
    void failedCarriesReason() {
        TaskHandle result = TaskWatcher.poll(new ScriptedPoller(TaskStatus.FAILED),
                TaskHandle.pending("t-1"), fastPolicy(), CancellationToken.none());
        assertEquals(TaskStatus.FAILED, result.status());
        assertEquals("配额不足", result.errorMessage());
    }

    @Test
    @DisplayName("总超时抛超时异常（不是静默返回「还在跑」）")
    void overallTimeoutThrows() {
        PollingPolicy policy = new PollingPolicy(Duration.ofMillis(10), Duration.ofMillis(20),
                1.0, Duration.ofMillis(60));
        ModelTimeoutException error = assertThrows(ModelTimeoutException.class,
                () -> TaskWatcher.poll(new ScriptedPoller(TaskStatus.RUNNING), TaskHandle.pending("t-1"),
                        policy, CancellationToken.none()));
        assertEquals(60, error.timeoutMillis());
    }

    @Test
    @DisplayName("取消：令牌触发后立刻停（不等下一次刷新）")
    void cancellationStopsPolling() {
        CancellationToken token = CancellationToken.create();
        PollingPolicy policy = new PollingPolicy(Duration.ofMillis(50), Duration.ofMillis(50),
                1.0, Duration.ofMinutes(5));
        token.cancel();
        assertThrows(CancellationException.class,
                () -> TaskWatcher.poll(new ScriptedPoller(TaskStatus.RUNNING), TaskHandle.pending("t-1"),
                        policy, token));
    }

    @Test
    @DisplayName("已经是终态：不再刷新，直接返回")
    void terminalHandleIsReturnedAsIs() {
        ScriptedPoller poller = new ScriptedPoller(TaskStatus.SUCCEEDED);
        TaskHandle done = TaskHandle.succeeded("t-9", List.of());
        TaskHandle result = TaskWatcher.poll(poller, done, fastPolicy(), CancellationToken.none());
        assertSame(done, result);
        assertEquals(0, poller.calls.get(), "终态不该再打扰服务端");
    }

    @Test
    @DisplayName("进度是可选信息：默认实现交出「不知道」而不是 0")
    void defaultProgressIsUnknown() {
        TaskUpdate update = new ScriptedPoller(TaskStatus.RUNNING).refreshDetailed(TaskHandle.pending("t-1"));
        assertEquals(TaskStatus.RUNNING, update.handle().status());
        assertEquals(null, update.progressPercent(), "没实现进度的一方要交 null（不知道），不是 0");
    }

    /** 很快的轮询策略（测试里不想真等）。 */
    private static PollingPolicy fastPolicy() {
        return new PollingPolicy(Duration.ofMillis(1), Duration.ofMillis(2), 1.0, Duration.ofSeconds(5));
    }
}
