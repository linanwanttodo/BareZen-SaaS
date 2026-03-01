package com.barezen.saas.common.messaging.consumer;

/**
 * 消费重试策略。
 *
 * <p>可重试异常使用指数退避 1、2、4、8 秒，最多投递 5 次
 * （首次加 4 次重试），超限后拒绝消息进入 DLQ。不可重试异常直接进入 DLQ，
 * 不占用重试次数。</p>
 */
public final class RetryPolicy {

    /** 退避基数，单位毫秒。 */
    public static final int[] BACKOFF_MILLIS = {1_000, 2_000, 4_000, 8_000};

    /** 最多投递次数：首次加 4 次重试。 */
    public static final int MAX_DELIVERIES = 5;

    /**
     * 消费者默认预取数量。
     */
    public static final int DEFAULT_PREFETCH = 10;

    /**
     * 第 attempt 次投递失败后的退避毫秒数；超过重试次数返回 -1 表示应进入 DLQ。
     *
     * @param deliveryAttempt 当前投递次数，从 1 开始
     */
    public static long backoffMillis(int deliveryAttempt) {
        if (deliveryAttempt < 1) {
            throw new IllegalArgumentException("投递次数从 1 开始");
        }
        if (deliveryAttempt >= MAX_DELIVERIES) {
            return -1;
        }
        return BACKOFF_MILLIS[Math.min(deliveryAttempt - 1, BACKOFF_MILLIS.length - 1)];
    }

    /**
     * 是否还有重试机会。
     */
    public static boolean retryable(int deliveryAttempt) {
        return backoffMillis(deliveryAttempt) > 0;
    }

    private RetryPolicy() {
    }
}
