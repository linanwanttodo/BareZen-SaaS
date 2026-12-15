package com.barezen.saas.payment.provider;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * 微信通知时间戳窗口：前后 5 分钟内有效，超窗或非法值拒绝。
 */
class WechatProviderTimestampTest {

    @Test
    void acceptsWithinWindow() {
        assertTrue(WechatProvider.freshTimestamp("1000", 1000));
        assertTrue(WechatProvider.freshTimestamp("1000", 1300));
        assertTrue(WechatProvider.freshTimestamp("1000", 700));
    }

    @Test
    void rejectsOutsideWindow() {
        assertFalse(WechatProvider.freshTimestamp("1000", 1301));
        assertFalse(WechatProvider.freshTimestamp("1000", 699));
    }

    @Test
    void rejectsMalformed() {
        assertFalse(WechatProvider.freshTimestamp("not-a-timestamp", 1000));
    }
}
