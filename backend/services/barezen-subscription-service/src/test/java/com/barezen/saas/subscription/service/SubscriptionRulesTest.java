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
    void computesPeriodEndByCalendar() {
        Instant start = Instant.parse("2026-01-01T00:00:00Z");

        assertEquals(start.atZone(java.time.ZoneOffset.UTC).plusMonths(1).toInstant(),
                SubscriptionRules.periodEnd(start, BillingInterval.MONTH, 1));
        assertEquals(start.atZone(java.time.ZoneOffset.UTC).plusMonths(12).toInstant(),
                SubscriptionRules.periodEnd(start, BillingInterval.MONTH, 12));
        assertEquals(start.atZone(java.time.ZoneOffset.UTC).plusYears(1).toInstant(),
                SubscriptionRules.periodEnd(start, BillingInterval.YEAR, 1));
    }

    @Test
    void clampsMonthEndToLastValidDay() {
        Instant start = Instant.parse("2026-01-31T12:00:00Z");

        assertEquals(Instant.parse("2026-02-28T12:00:00Z"),
                SubscriptionRules.periodEnd(start, BillingInterval.MONTH, 1));
    }

    @Test
    void clampsLeapYearFebruaryEnd() {
        Instant start = Instant.parse("2028-01-31T12:00:00Z");

        assertEquals(Instant.parse("2028-02-29T12:00:00Z"),
                SubscriptionRules.periodEnd(start, BillingInterval.MONTH, 1));
    }

    @Test
    void yearlyRenewalKeepsAnniversaryDay() {
        Instant start = Instant.parse("2026-03-15T00:00:00Z");

        // 2026 平年到 2027 平年：周年日保持 3 月 15 日，而不是 365 天顺延到 3 月 14/16 日
        assertEquals(Instant.parse("2027-03-15T00:00:00Z"),
                SubscriptionRules.periodEnd(start, BillingInterval.YEAR, 1));
    }

    @Test
    void monthEndAnchorIsRestoredAcrossRenewals() {
        Instant start = Instant.parse("2026-01-31T10:00:00Z");
        int anchor = SubscriptionRules.anchorDay(start);

        Instant firstEnd = SubscriptionRules.periodEnd(start, anchor, BillingInterval.MONTH, 1);
        Instant secondEnd = SubscriptionRules.periodEnd(firstEnd, anchor, BillingInterval.MONTH, 1);
        Instant thirdEnd = SubscriptionRules.periodEnd(secondEnd, anchor, BillingInterval.MONTH, 1);
        Instant fourthEnd = SubscriptionRules.periodEnd(thirdEnd, anchor, BillingInterval.MONTH, 1);

        // 2 月被截断只是当期，续费回到 31 日；31 日不足的月份取月末
        assertEquals(Instant.parse("2026-02-28T10:00:00Z"), firstEnd);
        assertEquals(Instant.parse("2026-03-31T10:00:00Z"), secondEnd);
        assertEquals(Instant.parse("2026-04-30T10:00:00Z"), thirdEnd);
        assertEquals(Instant.parse("2026-05-31T10:00:00Z"), fourthEnd);
    }

    @Test
    void leapDayAnchorIsRestoredOnNextLeapYear() {
        Instant start = Instant.parse("2028-02-29T08:00:00Z");
        int anchor = SubscriptionRules.anchorDay(start);

        Instant first = SubscriptionRules.periodEnd(start, anchor, BillingInterval.YEAR, 1);
        Instant second = SubscriptionRules.periodEnd(first, anchor, BillingInterval.YEAR, 1);
        Instant third = SubscriptionRules.periodEnd(second, anchor, BillingInterval.YEAR, 1);
        Instant fourth = SubscriptionRules.periodEnd(third, anchor, BillingInterval.YEAR, 1);

        assertEquals(Instant.parse("2029-02-28T08:00:00Z"), first);
        assertEquals(Instant.parse("2030-02-28T08:00:00Z"), second);
        assertEquals(Instant.parse("2031-02-28T08:00:00Z"), third);
        assertEquals(Instant.parse("2032-02-29T08:00:00Z"), fourth);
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
        assertTrue(SubscriptionRules.canScheduleCancel(SubscriptionStatus.TRIALING));
        assertFalse(SubscriptionRules.canScheduleCancel(SubscriptionStatus.CANCELED));
        assertFalse(SubscriptionRules.canScheduleCancel(SubscriptionStatus.INCOMPLETE));
        assertFalse(SubscriptionRules.canScheduleCancel(SubscriptionStatus.PAUSED));

        assertTrue(SubscriptionRules.canCancelNow(SubscriptionStatus.ACTIVE));
        assertTrue(SubscriptionRules.canCancelNow(SubscriptionStatus.TRIALING));
        assertFalse(SubscriptionRules.canCancelNow(SubscriptionStatus.CANCELED));
        assertFalse(SubscriptionRules.canCancelNow(SubscriptionStatus.EXPIRED));

        assertTrue(SubscriptionRules.canResume(SubscriptionStatus.ACTIVE, true));
        assertFalse(SubscriptionRules.canResume(SubscriptionStatus.ACTIVE, false));
        assertTrue(SubscriptionRules.canResume(SubscriptionStatus.TRIALING, true));
        assertFalse(SubscriptionRules.canResume(SubscriptionStatus.TRIALING, false));
        assertFalse(SubscriptionRules.canResume(SubscriptionStatus.CANCELED, true));
        assertFalse(SubscriptionRules.canResume(SubscriptionStatus.INCOMPLETE, true));
    }

    @Test
    void pauseAndResumeRulesMatchStateMachine() {
        assertTrue(SubscriptionRules.canPause(SubscriptionStatus.ACTIVE));
        assertFalse(SubscriptionRules.canPause(SubscriptionStatus.TRIALING),
                "试用期不允许暂停，避免试用无限延长");
        assertFalse(SubscriptionRules.canPause(SubscriptionStatus.PAUSED));
        assertFalse(SubscriptionRules.canPause(SubscriptionStatus.PAST_DUE));
        assertFalse(SubscriptionRules.canPause(SubscriptionStatus.EXPIRED));
        assertFalse(SubscriptionRules.canPause(SubscriptionStatus.CANCELED));

        assertTrue(SubscriptionRules.canResumeFromPause(SubscriptionStatus.PAUSED));
        assertFalse(SubscriptionRules.canResumeFromPause(SubscriptionStatus.ACTIVE));
        assertFalse(SubscriptionRules.canResumeFromPause(SubscriptionStatus.EXPIRED));
    }

    @Test
    void everyStatusHasExplicitTransitionExpectation() {
        // 白盒枚举全覆盖：新增状态时必须同步更新本表，防止漏配转移规则
        for (SubscriptionStatus status : SubscriptionStatus.values()) {
            switch (status) {
                case ACTIVE -> {
                    assertTrue(SubscriptionRules.canCancelNow(status));
                    assertTrue(SubscriptionRules.canScheduleCancel(status));
                    assertTrue(SubscriptionRules.canPause(status));
                    assertFalse(SubscriptionRules.canResumeFromPause(status));
                }
                case TRIALING -> {
                    assertTrue(SubscriptionRules.canCancelNow(status));
                    assertTrue(SubscriptionRules.canScheduleCancel(status));
                    assertFalse(SubscriptionRules.canPause(status));
                }
                case PAUSED -> {
                    assertTrue(SubscriptionRules.canResumeFromPause(status));
                    assertFalse(SubscriptionRules.canCancelNow(status));
                    assertFalse(SubscriptionRules.canPause(status));
                }
                case INCOMPLETE, PAST_DUE, EXPIRED, CANCELED -> {
                    assertFalse(SubscriptionRules.canCancelNow(status));
                    assertFalse(SubscriptionRules.canScheduleCancel(status));
                    assertFalse(SubscriptionRules.canPause(status));
                    assertFalse(SubscriptionRules.canResumeFromPause(status));
                }
            }
        }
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
