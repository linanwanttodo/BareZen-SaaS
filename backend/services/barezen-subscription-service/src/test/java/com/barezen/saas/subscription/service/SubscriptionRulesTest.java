package com.barezen.saas.subscription.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.subscription.billing.BillingInterval;
import com.barezen.saas.subscription.checkout.CheckoutSessionStatus;
import com.barezen.saas.subscription.subscription.SubscriptionStatus;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * Subscription 领域规则单元测试。
 */
class SubscriptionRulesTest {

    @Test
    void normalizesOptionalUrlsAndRejectsUnsafeSchemes() {
        assertNull(SubscriptionRules.normalizeOptionalUrl(null, "successUrl"));
        assertNull(SubscriptionRules.normalizeOptionalUrl("   ", "successUrl"));
        assertEquals("https://example.com/success",
                SubscriptionRules.normalizeOptionalUrl(
                        "  https://example.com/success  ", "successUrl"));
        assertEquals("http://example.com/cancel",
                SubscriptionRules.normalizeOptionalUrl("http://example.com/cancel", "cancelUrl"));

        BareZenException ftp = assertThrows(BareZenException.class,
                () -> SubscriptionRules.normalizeOptionalUrl("ftp://example.com/x", "successUrl"));
        assertEquals(CommonErrorCode.INVALID_ARGUMENT, ftp.errorCode());
        assertTrue(ftp.details().containsKey("successUrl"));

        BareZenException noHost = assertThrows(BareZenException.class,
                () -> SubscriptionRules.normalizeOptionalUrl("https://", "cancelUrl"));
        assertEquals(CommonErrorCode.INVALID_ARGUMENT, noHost.errorCode());
        assertTrue(noHost.details().containsKey("cancelUrl"));

        BareZenException tooLong = assertThrows(BareZenException.class,
                () -> SubscriptionRules.normalizeOptionalUrl(
                        "https://example.com/" + "a".repeat(500), "successUrl"));
        assertEquals(CommonErrorCode.INVALID_ARGUMENT, tooLong.errorCode());
        assertTrue(tooLong.details().containsKey("successUrl"));
    }

    @Test
    void parsesBillingIntervalsAndCounts() {
        assertEquals(BillingInterval.MONTH, SubscriptionRules.parseBillingInterval("MONTH"));
        assertEquals(BillingInterval.YEAR, SubscriptionRules.parseBillingInterval(" YEAR "));
        assertEquals(1, SubscriptionRules.requireIntervalCount(1));
        assertEquals(12, SubscriptionRules.requireIntervalCount(12));

        assertInvalidBilling("WEEK");
        assertInvalidBilling(null);
        assertInvalidCount(0);
        assertInvalidCount(13);
        assertInvalidCount(null);
    }

    @Test
    void computesPeriodEndByThirtyOrThreeHundredSixtyFiveDays() {
        Instant start = Instant.parse("2026-01-01T00:00:00Z");

        assertEquals(start.plus(Duration.ofDays(30)),
                SubscriptionRules.periodEnd(start, BillingInterval.MONTH, 1));
        assertEquals(start.plus(Duration.ofDays(360)),
                SubscriptionRules.periodEnd(start, BillingInterval.MONTH, 12));
        assertEquals(start.plus(Duration.ofDays(365)),
                SubscriptionRules.periodEnd(start, BillingInterval.YEAR, 1));
    }

    @Test
    void onlyOpenUnexpiredSessionCanComplete() {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");

        assertTrue(SubscriptionRules.canComplete(
                CheckoutSessionStatus.OPEN, now.plusSeconds(60), now));
        assertFalse(SubscriptionRules.canComplete(
                CheckoutSessionStatus.OPEN, now.minusSeconds(1), now));
        assertFalse(SubscriptionRules.canComplete(
                CheckoutSessionStatus.COMPLETED, now.plusSeconds(60), now));
        assertFalse(SubscriptionRules.canComplete(
                CheckoutSessionStatus.EXPIRED, now.plusSeconds(60), now));
        assertFalse(SubscriptionRules.canComplete(
                CheckoutSessionStatus.CANCELED, now.plusSeconds(60), now));
    }

    @Test
    void onlyActiveSubscriptionCanBeCanceledOrResumed() {
        assertTrue(SubscriptionRules.canScheduleCancel(SubscriptionStatus.ACTIVE));
        assertFalse(SubscriptionRules.canScheduleCancel(SubscriptionStatus.CANCELED));
        assertFalse(SubscriptionRules.canScheduleCancel(SubscriptionStatus.INCOMPLETE));

        assertTrue(SubscriptionRules.canCancelNow(SubscriptionStatus.ACTIVE));
        assertFalse(SubscriptionRules.canCancelNow(SubscriptionStatus.CANCELED));

        assertTrue(SubscriptionRules.canResume(SubscriptionStatus.ACTIVE, true));
        assertFalse(SubscriptionRules.canResume(SubscriptionStatus.ACTIVE, false));
        assertFalse(SubscriptionRules.canResume(SubscriptionStatus.CANCELED, true));
        assertFalse(SubscriptionRules.canResume(SubscriptionStatus.INCOMPLETE, true));
    }

    @Test
    void normalizesEmailAndRejectsInvalidValues() {
        assertEquals("user@example.com", SubscriptionRules.requireEmail("  User@Example.COM "));

        BareZenException invalidEmail = assertThrows(BareZenException.class,
                () -> SubscriptionRules.requireEmail("not-an-email"));
        assertEquals(CommonErrorCode.INVALID_ARGUMENT, invalidEmail.errorCode());
        assertTrue(invalidEmail.details().containsKey("email"));

        BareZenException blankName = assertThrows(BareZenException.class,
                () -> SubscriptionRules.requireName("  "));
        assertEquals(CommonErrorCode.INVALID_ARGUMENT, blankName.errorCode());
        assertTrue(blankName.details().containsKey("name"));
    }

    private static void assertInvalidBilling(String value) {
        BareZenException exception = assertThrows(BareZenException.class,
                () -> SubscriptionRules.parseBillingInterval(value));
        assertEquals(CommonErrorCode.INVALID_ARGUMENT, exception.errorCode());
        assertTrue(exception.details().containsKey("billingInterval"));
    }

    private static void assertInvalidCount(Integer value) {
        BareZenException exception = assertThrows(BareZenException.class,
                () -> SubscriptionRules.requireIntervalCount(value));
        assertEquals(CommonErrorCode.INVALID_ARGUMENT, exception.errorCode());
        assertTrue(exception.details().containsKey("intervalCount"));
    }
}
