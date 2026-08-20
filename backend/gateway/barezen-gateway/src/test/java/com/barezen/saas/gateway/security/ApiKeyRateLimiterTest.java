package com.barezen.saas.gateway.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * 开放 API 限流单元测试：地址与应用 Key 两级配额。
 */
class ApiKeyRateLimiterTest {

    @Test
    void limitsPerApplicationAcrossAddresses() {
        ApiKeyRateLimiter limiter = new ApiKeyRateLimiter(1, 100);

        assertTrue(limiter.allow("203.0.113.1", "app-1").block());
        assertFalse(limiter.allow("203.0.113.2", "app-1").block());
        assertTrue(limiter.allow("203.0.113.2", "app-2").block());
    }

    @Test
    void limitsPerAddressAcrossRotatedKeys() {
        ApiKeyRateLimiter limiter = new ApiKeyRateLimiter(100, 2);

        assertTrue(limiter.allow("203.0.113.9", "rotated-1").block());
        assertTrue(limiter.allow("203.0.113.9", "rotated-2").block());
        assertFalse(limiter.allow("203.0.113.9", "rotated-3").block());
        assertTrue(limiter.allow("203.0.113.10", "rotated-3").block());
    }

    @Test
    void addressQuotaAppliesEvenWhenKeyQuotaIsDisabled() {
        ApiKeyRateLimiter limiter = new ApiKeyRateLimiter(0, 1);

        assertTrue(limiter.allow("203.0.113.9", "app-1").block());
        assertFalse(limiter.allow("203.0.113.9", "app-2").block());
    }

    @Test
    void disabledWhenBothQuotasAreZero() {
        ApiKeyRateLimiter limiter = new ApiKeyRateLimiter(0, 0);

        assertTrue(limiter.allow("203.0.113.9", "app-1").block());
        assertTrue(limiter.allow("203.0.113.9", "app-1").block());
    }
}
