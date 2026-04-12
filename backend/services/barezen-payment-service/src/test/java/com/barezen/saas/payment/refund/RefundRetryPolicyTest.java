package com.barezen.saas.payment.refund;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * 退款重试退避策略单元测试。
 */
class RefundRetryPolicyTest {

    private static final Instant NOW = Instant.parse("2026-11-28T00:00:00Z");

    @Test
    void firstRetryWaitsOneMinute() {
        assertEquals(NOW.plus(Duration.ofMinutes(1)),
                RefundRetryPolicy.nextRetryAt(1, NOW).orElseThrow());
    }

    @Test
    void fifthRetryWaitsSixtyMinutes() {
        assertEquals(NOW.plus(Duration.ofMinutes(60)),
                RefundRetryPolicy.nextRetryAt(5, NOW).orElseThrow());
    }

    @Test
    void exhaustedRetriesHaveNoNextTime() {
        assertTrue(RefundRetryPolicy.nextRetryAt(6, NOW).isEmpty());
        assertTrue(RefundRetryPolicy.nextRetryAt(0, NOW).isEmpty());
    }
}
