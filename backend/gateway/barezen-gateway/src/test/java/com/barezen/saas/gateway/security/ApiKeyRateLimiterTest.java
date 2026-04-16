package com.barezen.saas.gateway.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * 开放 API 限流单元测试。
 */
class ApiKeyRateLimiterTest {

    @Test
    void limitsPerApplication() {
        ApiKeyRateLimiter limiter = new ApiKeyRateLimiter(1);

        assertTrue(limiter.allow("app-1"));
        assertFalse(limiter.allow("app-1"));
        assertTrue(limiter.allow("app-2"));
    }

    @Test
    void disabledWhenPerMinuteIsZero() {
        ApiKeyRateLimiter limiter = new ApiKeyRateLimiter(0);

        assertTrue(limiter.allow("app-1"));
        assertTrue(limiter.allow("app-1"));
    }
}
