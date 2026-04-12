package com.barezen.saas.payment.refund;

import java.time.Instant;
import java.util.Optional;

/**
 * 退款自动重试策略。
 *
 * <p>首次失败后 1 分钟重试，随后 5、15、30、60 分钟；共 5 次自动重试，
 * 超过后保留 FAILED 记录等待人工处理。</p>
 */
public final class RefundRetryPolicy {

    public static final int MAX_AUTO_RETRIES = 5;
    private static final long[] BACKOFF_MINUTES = {1, 5, 15, 30, 60};

    private RefundRetryPolicy() {
    }

    /**
     * 根据已重试次数计算下次重试时间；超过上限返回空。
     */
    public static Optional<Instant> nextRetryAt(int retryCount, Instant now) {
        if (retryCount <= 0 || retryCount > BACKOFF_MINUTES.length) {
            return Optional.empty();
        }
        return Optional.of(now.plusSeconds(BACKOFF_MINUTES[retryCount - 1] * 60));
    }
}
