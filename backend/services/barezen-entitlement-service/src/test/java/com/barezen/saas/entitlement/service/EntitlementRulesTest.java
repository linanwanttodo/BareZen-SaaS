package com.barezen.saas.entitlement.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * 权益领域规则单元测试。
 */
class EntitlementRulesTest {

    private static final Instant NOW = Instant.parse("2026-11-28T00:00:00Z");

    @Test
    void acceptsValidFeatureCodesAndNormalizesWhitespace() {
        assertEquals("ab", EntitlementRules.requireFeatureCode("ab"));
        assertEquals("api_calls", EntitlementRules.requireFeatureCode("api_calls"));
        assertEquals("api2", EntitlementRules.requireFeatureCode(" api2 "));
        String longest = "a" + "b".repeat(48);
        assertEquals(longest, EntitlementRules.requireFeatureCode(longest));
    }

    @Test
    void rejectsInvalidFeatureCodes() {
        assertInvalid("code", () -> EntitlementRules.requireFeatureCode(null));
        assertInvalid("code", () -> EntitlementRules.requireFeatureCode("a"));
        assertInvalid("code", () -> EntitlementRules.requireFeatureCode("Abc"));
        assertInvalid("code", () -> EntitlementRules.requireFeatureCode("1abc"));
        assertInvalid("code", () -> EntitlementRules.requireFeatureCode("ab-cd"));
        assertInvalid("code", () -> EntitlementRules.requireFeatureCode("a" + "b".repeat(49)));
    }

    @Test
    void requiresFeatureName() {
        assertEquals("接口调用", EntitlementRules.requireFeatureName(" 接口调用 "));

        assertInvalid("name", () -> EntitlementRules.requireFeatureName(null));
        assertInvalid("name", () -> EntitlementRules.requireFeatureName("   "));
        assertInvalid("name", () -> EntitlementRules.requireFeatureName("x".repeat(101)));
    }

    @Test
    void normalizesAndValidatesFeatureType() {
        assertEquals("QUOTA", EntitlementRules.requireFeatureType(" quota "));
        assertEquals("BOOLEAN", EntitlementRules.requireFeatureType("Boolean"));

        assertInvalid("type", () -> EntitlementRules.requireFeatureType(null));
        assertInvalid("type", () -> EntitlementRules.requireFeatureType("LIMIT"));
    }

    @Test
    void allowsNullLimitAndRejectsNegativeLimit() {
        assertNull(EntitlementRules.requireLimitValue(null));
        assertEquals(0L, EntitlementRules.requireLimitValue(0L));
        assertEquals(10000L, EntitlementRules.requireLimitValue(10000L));

        assertInvalid("limitValue", () -> EntitlementRules.requireLimitValue(-1L));
    }

    @Test
    void requiresValidPeriod() {
        EntitlementRules.requirePeriod(NOW, NOW.plusSeconds(60));

        assertInvalid("periodStart", () -> EntitlementRules.requirePeriod(null, NOW));
        assertInvalid("periodEnd", () -> EntitlementRules.requirePeriod(NOW, null));
        assertInvalid("periodStart", () -> EntitlementRules.requirePeriod(NOW, NOW));
        assertInvalid("periodStart",
                () -> EntitlementRules.requirePeriod(NOW, NOW.minusSeconds(1)));
    }

    @Test
    void acceptsAmountBoundaries() {
        assertEquals(1L, EntitlementRules.requireAmount(1L));
        assertEquals(1_000_000_000L, EntitlementRules.requireAmount(1_000_000_000L));

        assertInvalid("amount", () -> EntitlementRules.requireAmount(0L));
        assertInvalid("amount", () -> EntitlementRules.requireAmount(1_000_000_001L));
        assertInvalid("amount", () -> EntitlementRules.requireAmount(null));
    }

    @Test
    void derivesStatusFromPeriodEnd() {
        assertEquals(EntitlementRules.STATUS_ACTIVE,
                EntitlementRules.statusFor(NOW.plusSeconds(1), NOW));
        assertEquals(EntitlementRules.STATUS_ACTIVE,
                EntitlementRules.statusFor(NOW, NOW));
        assertEquals(EntitlementRules.STATUS_EXPIRED,
                EntitlementRules.statusFor(NOW.minusSeconds(1), NOW));
    }

    @Test
    void usabilityRequiresActiveStatusAndPeriodCoverage() {
        Instant start = NOW.minus(Duration.ofHours(1));
        Instant end = NOW.plus(Duration.ofHours(1));

        assertTrue(EntitlementRules.isUsable(
                EntitlementRules.STATUS_ACTIVE, start, end, NOW));
        assertTrue(EntitlementRules.isUsable(
                EntitlementRules.STATUS_ACTIVE, start, end, start));
        assertTrue(EntitlementRules.isUsable(
                EntitlementRules.STATUS_ACTIVE, start, end, end));
        assertFalse(EntitlementRules.isUsable(
                EntitlementRules.STATUS_EXPIRED, start, end, NOW));
        assertFalse(EntitlementRules.isUsable(
                EntitlementRules.STATUS_ACTIVE, start, end, start.minusSeconds(1)));
        assertFalse(EntitlementRules.isUsable(
                EntitlementRules.STATUS_ACTIVE, start, end, end.plusSeconds(1)));
        assertFalse(EntitlementRules.isUsable(
                EntitlementRules.STATUS_ACTIVE, start, end, null));
    }

    @Test
    void effectiveStatusFlipsStaleActiveRowToExpired() {
        Instant start = NOW.minus(Duration.ofHours(2));
        Instant end = NOW.minus(Duration.ofHours(1));

        assertEquals(EntitlementRules.STATUS_EXPIRED,
                EntitlementRules.effectiveStatus(EntitlementRules.STATUS_ACTIVE, end, NOW));
        assertEquals(EntitlementRules.STATUS_ACTIVE,
                EntitlementRules.effectiveStatus(EntitlementRules.STATUS_ACTIVE, NOW, NOW));
        assertEquals(EntitlementRules.STATUS_ACTIVE,
                EntitlementRules.effectiveStatus(EntitlementRules.STATUS_ACTIVE,
                        NOW.plusSeconds(1), NOW));
        assertEquals(EntitlementRules.STATUS_REVOKED,
                EntitlementRules.effectiveStatus(EntitlementRules.STATUS_REVOKED, end, NOW));
        assertEquals(EntitlementRules.STATUS_EXPIRED,
                EntitlementRules.effectiveStatus(EntitlementRules.STATUS_EXPIRED, end, NOW));
        assertEquals(EntitlementRules.STATUS_ACTIVE,
                EntitlementRules.effectiveStatus(EntitlementRules.STATUS_ACTIVE, null, NOW));
        assertEquals(EntitlementRules.STATUS_ACTIVE,
                EntitlementRules.effectiveStatus(EntitlementRules.STATUS_ACTIVE, end, null));
    }

    @Test
    void computesRemainingWithoutGoingNegative() {
        assertNull(EntitlementRules.remaining(null, 10L));
        assertEquals(70L, EntitlementRules.remaining(100L, 30L));
        assertEquals(0L, EntitlementRules.remaining(10L, 10L));
        assertEquals(0L, EntitlementRules.remaining(10L, 20L));
    }

    private static void assertInvalid(String field, Runnable action) {
        BareZenException exception = assertThrows(BareZenException.class, action::run);
        assertEquals(CommonErrorCode.INVALID_ARGUMENT, exception.errorCode());
        assertTrue(exception.details().containsKey(field),
                "期望 details 包含字段 " + field + "，实际 " + exception.details());
    }
}