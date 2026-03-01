package com.barezen.saas.common.messaging.consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RetryPolicyTest {

    @Test
    void backoffFollowsExponentialSchedule() {
        assertEquals(1_000, RetryPolicy.backoffMillis(1));
        assertEquals(2_000, RetryPolicy.backoffMillis(2));
        assertEquals(4_000, RetryPolicy.backoffMillis(3));
        assertEquals(8_000, RetryPolicy.backoffMillis(4));
    }

    @Test
    void stopsRetryingAfterMaxDeliveries() {
        assertEquals(-1, RetryPolicy.backoffMillis(5));
        assertFalse(RetryPolicy.retryable(5));
        assertTrue(RetryPolicy.retryable(4));
    }

    @Test
    void rejectsInvalidAttempt() {
        assertThrows(IllegalArgumentException.class, () -> RetryPolicy.backoffMillis(0));
    }

    @Test
    void maxDeliveriesIsFirstPlusFourRetries() {
        assertEquals(5, RetryPolicy.MAX_DELIVERIES);
        assertEquals(10, RetryPolicy.DEFAULT_PREFETCH);
    }
}
