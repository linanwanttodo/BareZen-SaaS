package com.barezen.saas.usage.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * Usage 领域规则单元测试。
 */
class UsageRulesTest {

    private static final Instant NOW = Instant.parse("2026-11-28T00:00:00Z");

    @Test
    void acceptsValidMeterCodesAndNormalizesWhitespace() {
        assertEquals("ab", UsageRules.requireCode("ab"));
        assertEquals("demo-requests", UsageRules.requireCode("demo-requests"));
        assertEquals("api2", UsageRules.requireCode(" api2 "));
        String longest = "a" + "b".repeat(48);
        assertEquals(longest, UsageRules.requireCode(longest));
    }

    @Test
    void rejectsInvalidMeterCodes() {
        assertInvalid("code", () -> UsageRules.requireCode(null));
        assertInvalid("code", () -> UsageRules.requireCode("a"));
        assertInvalid("code", () -> UsageRules.requireCode("Abc"));
        assertInvalid("code", () -> UsageRules.requireCode("1abc"));
        assertInvalid("code", () -> UsageRules.requireCode("ab_cd"));
        assertInvalid("code", () -> UsageRules.requireCode("a" + "b".repeat(49)));
    }

    @Test
    void requiresMeterName() {
        assertEquals("请求数", UsageRules.requireName(" 请求数 "));

        assertInvalid("name", () -> UsageRules.requireName(null));
        assertInvalid("name", () -> UsageRules.requireName("   "));
        assertInvalid("name", () -> UsageRules.requireName("x".repeat(101)));
    }

    @Test
    void requiresMeterUnit() {
        assertEquals("requests", UsageRules.requireUnit(" requests "));

        assertInvalid("unit", () -> UsageRules.requireUnit(null));
        assertInvalid("unit", () -> UsageRules.requireUnit(""));
        assertInvalid("unit", () -> UsageRules.requireUnit("x".repeat(31)));
    }

    @Test
    void acceptsQuantityBoundaries() {
        assertEquals(1L, UsageRules.requireQuantity(1L));
        assertEquals(1_000_000_000L, UsageRules.requireQuantity(1_000_000_000L));

        assertInvalid("quantity", () -> UsageRules.requireQuantity(0L));
        assertInvalid("quantity", () -> UsageRules.requireQuantity(1_000_000_001L));
        assertInvalid("quantity", () -> UsageRules.requireQuantity(null));
    }

    @Test
    void rejectsOccurredAtTooFarInTheFuture() {
        assertEquals(NOW, UsageRules.requireOccurredAt(NOW, NOW));
        assertEquals(NOW.plus(UsageRules.MAX_FUTURE_OFFSET),
                UsageRules.requireOccurredAt(NOW.plus(UsageRules.MAX_FUTURE_OFFSET), NOW));
        assertEquals(NOW.minusSeconds(3600),
                UsageRules.requireOccurredAt(NOW.minusSeconds(3600), NOW));

        assertInvalid("occurredAt", () -> UsageRules.requireOccurredAt(null, NOW));
        assertInvalid("occurredAt", () -> UsageRules.requireOccurredAt(
                NOW.plus(UsageRules.MAX_FUTURE_OFFSET).plusSeconds(1), NOW));
    }

    @Test
    void acceptsIdempotencyKeyLengthBoundaries() {
        assertEquals("abcdefgh", UsageRules.requireIdempotencyKey("abcdefgh"));
        assertEquals("x".repeat(100), UsageRules.requireIdempotencyKey("x".repeat(100)));
        assertEquals("key12345", UsageRules.requireIdempotencyKey(" key12345 "));

        assertInvalid("idempotencyKey", () -> UsageRules.requireIdempotencyKey(null));
        assertInvalid("idempotencyKey", () -> UsageRules.requireIdempotencyKey("        "));
        assertInvalid("idempotencyKey", () -> UsageRules.requireIdempotencyKey("1234567"));
        assertInvalid("idempotencyKey",
                () -> UsageRules.requireIdempotencyKey("x".repeat(101)));
    }

    @Test
    void acceptsOpaquePropertiesWithinLimit() {
        assertNull(UsageRules.requireProperties(null));
        assertEquals("", UsageRules.requireProperties(""));
        assertEquals("x".repeat(2000), UsageRules.requireProperties("x".repeat(2000)));

        assertInvalid("properties",
                () -> UsageRules.requireProperties("x".repeat(2001)));
    }

    @Test
    void requiresBothRangeEndpoints() {
        UsageRules.requireRange(NOW.minusSeconds(60), NOW);

        assertInvalid("from", () -> UsageRules.requireRange(null, NOW));
        assertInvalid("to", () -> UsageRules.requireRange(NOW, null));
    }

    @Test
    void normalizesVoidReasonWithinLimit() {
        assertNull(UsageRules.normalizeVoidReason(null));
        assertNull(UsageRules.normalizeVoidReason("   "));
        assertEquals("重复上报", UsageRules.normalizeVoidReason("  重复上报 "));
        assertEquals("x".repeat(200), UsageRules.normalizeVoidReason("x".repeat(200)));

        assertInvalid("reason", () -> UsageRules.normalizeVoidReason("x".repeat(201)));
    }

    private static void assertInvalid(String field, Runnable action) {
        BareZenException exception = assertThrows(BareZenException.class, action::run);
        assertEquals(CommonErrorCode.INVALID_ARGUMENT, exception.errorCode());
        assertTrue(exception.details().containsKey(field),
                "期望 details 包含字段 " + field + "，实际 " + exception.details());
    }
}