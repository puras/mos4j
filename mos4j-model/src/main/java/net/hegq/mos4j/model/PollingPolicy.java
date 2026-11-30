package net.hegq.mos4j.model;

import java.time.Duration;

/**
 * 轮询策略（宿主定的节奏，不是框架定的）。
 *
 * <p><b>为什么轮询节奏归宿主</b>：多久查一次、查多久算超时、要不要退避——
 * 这些是成本与体验的取舍（查太勤会被限流，查太慢用户等不住）。
 * 框架只提供「刷新一次」这个原子动作（{@link TaskPoller}），
 * 把它们收进一个工具（{@link TaskWatcher}）是为了不让每家宿主重写一遍，
 * <b>但默认值与最终节奏由宿主决定</b>。
 *
 * @param initialInterval 首次间隔（正数）
 * @param maxInterval     间隔上限（正数，不小于首次间隔）
 * @param backoff         退避倍数（不小于 1.0；1.0 = 不退避）
 * @param overallTimeout  总超时（正数）
 */
public record PollingPolicy(Duration initialInterval, Duration maxInterval, Double backoff,
                             Duration overallTimeout) {

    /** 缺省首次间隔。 */
    public static final Duration DEFAULT_INITIAL_INTERVAL = Duration.ofSeconds(1);

    /** 缺省间隔上限。 */
    public static final Duration DEFAULT_MAX_INTERVAL = Duration.ofSeconds(30);

    /** 缺省退避倍数。 */
    public static final double DEFAULT_BACKOFF = 1.5;

    /** 缺省总超时。 */
    public static final Duration DEFAULT_OVERALL_TIMEOUT = Duration.ofMinutes(10);

    /**
     * @param initialInterval 首次间隔（可空 = 缺省；非正数 = 非法）
     * @param maxInterval     间隔上限（可空 = 缺省；非正数 = 非法）
     * @param backoff         退避倍数（可空 = 缺省；小于 1.0 = 非法）
     * @param overallTimeout  总超时（可空 = 缺省；非正数 = 非法）
     */
    public PollingPolicy {
        Duration effectiveInitial = initialInterval == null ? DEFAULT_INITIAL_INTERVAL : initialInterval;
        Duration effectiveMax = maxInterval == null ? DEFAULT_MAX_INTERVAL : maxInterval;
        double effectiveBackoff = backoff == null ? DEFAULT_BACKOFF : backoff;
        Duration effectiveTimeout = overallTimeout == null ? DEFAULT_OVERALL_TIMEOUT : overallTimeout;
        if (effectiveInitial.isNegative() || effectiveInitial.isZero()) {
            throw new IllegalArgumentException("llm: 轮询首次间隔必须为正数");
        }
        if (effectiveMax.isNegative() || effectiveMax.isZero()) {
            throw new IllegalArgumentException("llm: 轮询间隔上限必须为正数");
        }
        if (effectiveMax.compareTo(effectiveInitial) < 0) {
            throw new IllegalArgumentException("llm: 轮询间隔上限不能小于首次间隔");
        }
        if (effectiveBackoff < 1.0) {
            throw new IllegalArgumentException("llm: 退避倍数不能小于 1.0");
        }
        if (effectiveTimeout.isNegative() || effectiveTimeout.isZero()) {
            throw new IllegalArgumentException("llm: 轮询总超时必须为正数");
        }
        initialInterval = effectiveInitial;
        maxInterval = effectiveMax;
        backoff = effectiveBackoff;
        overallTimeout = effectiveTimeout;
    }

    /** 全缺省策略。 */
    public static PollingPolicy defaults() {
        return new PollingPolicy(null, null, null, null);
    }

    /**
     * 第 n 次等待（n 从 0 起）该等多久（退避后不超过上限）。
     *
     * @param attempt 已等待次数（0 = 第一次等待）
     * @return 等待时长
     */
    public Duration delayFor(int attempt) {
        double factor = Math.pow(backoff, Math.max(0, attempt));
        long millis = (long) (initialInterval.toMillis() * factor);
        return Duration.ofMillis(Math.min(millis, maxInterval.toMillis()));
    }
}
