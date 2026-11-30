package net.hegq.mos4j.model;

import net.hegq.mos4j.core.CancellationToken;

import java.time.Duration;

/**
 * 轮询工具（可选，<b>默认不装</b>）。
 *
 * <p><b>为什么是工具而不是框架行为</b>：底座只给「刷新一次」（{@link TaskPoller}），
 * 退避、总超时、终态判据这四件事每家宿主都会重写一遍——重写就会重写错
 * （典型错法：把 {@link TaskStatus#UNKNOWN} 当成终态，于是任务还在跑就被判失败）。
 * 这里把它们收成一份实现，但<b>由宿主显式调用</b>：框架不替宿主决定「查多久」，
 * 更不替它决定「查不出来算不算超时」。
 *
 * <p><b>四条口径</b>：
 * <ul>
 *   <li>{@code UNKNOWN} <b>不算终态</b>（继续等；猜成功会拿空产物当结果，猜失败会误杀在跑的任务）；</li>
 *   <li>终态必带原因（{@link TaskHandle} 自己保证：失败没有原因就不让构造）；</li>
 *   <li>总超时抛 {@link ModelTimeoutException}（不是静默返回「还在跑」——
 *       宿主会以为拿到结果了）；</li>
 *   <li>取消协作式（令牌触发即停；与其它族一致）。</li>
 * </ul>
 */
public final class TaskWatcher {

    private TaskWatcher() {
    }

    /**
     * 轮询到任务进入终态。
     *
     * @param poller 刷新器（协议层实现）
     * @param handle 当前句柄（至少要有任务号）
     * @param policy 轮询策略（可空 = {@link PollingPolicy#defaults() 缺省策略}）
     * @param token  取消令牌（可空 = 不取消）
     * @return 终态句柄（成功带产物，失败带原因）
     * @throws ModelTimeoutException 超过总超时仍未进入终态
     * @throws java.util.concurrent.CancellationException 令牌触发
     */
    public static TaskHandle poll(TaskPoller poller, TaskHandle handle, PollingPolicy policy,
                                  CancellationToken token) {
        if (poller == null) {
            throw new IllegalArgumentException("llm: 轮询要有刷新器");
        }
        if (handle == null) {
            throw new IllegalArgumentException("llm: 轮询要有任务句柄");
        }
        PollingPolicy effective = policy == null ? PollingPolicy.defaults() : policy;
        CancellationToken effectiveToken = token == null ? CancellationToken.none() : token;
        long deadline = System.nanoTime() + effective.overallTimeout().toNanos();
        int attempt = 0;
        TaskHandle current = handle;
        while (true) {
            effectiveToken.throwIfCancelled();
            if (current.terminal()) {
                return current;
            }
            TaskHandle refreshed = poller.refresh(current);
            if (refreshed == null) {
                throw new IllegalStateException("llm: 刷新器返回了空句柄");
            }
            current = refreshed;
            if (current.terminal()) {
                return current;
            }
            if (System.nanoTime() >= deadline) {
                throw new ModelTimeoutException(effective.overallTimeout().toMillis());
            }
            sleep(effective.delayFor(attempt), effectiveToken);
            attempt++;
        }
    }

    /** 等一会儿（分片等，好让取消及时生效）。 */
    private static void sleep(Duration duration, CancellationToken token) {
        long remaining = duration.toMillis();
        while (remaining > 0) {
            token.throwIfCancelled();
            long slice = Math.min(remaining, 100);
            try {
                Thread.sleep(slice);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new java.util.concurrent.CancellationException("轮询被中断");
            }
            remaining -= slice;
        }
        token.throwIfCancelled();
    }
}
