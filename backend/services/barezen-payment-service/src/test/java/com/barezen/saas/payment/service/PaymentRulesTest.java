package com.barezen.saas.payment.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.payment.intent.PaymentIntentStatus;
import org.junit.jupiter.api.Test;

/**
 * Payment 领域规则单元测试。
 */
class PaymentRulesTest {

    @Test
    void acceptsAmountBoundariesAndRejectsOutOfRange() {
        assertEquals(1L, PaymentRules.requireAmount(1L));
        assertEquals(100_000_000L, PaymentRules.requireAmount(100_000_000L));

        assertInvalidAmount(0L);
        assertInvalidAmount(-1L);
        assertInvalidAmount(100_000_001L);
        assertInvalidAmount(null);
    }

    @Test
    void normalizesCurrencyToUppercaseAndRejectsInvalidValues() {
        assertEquals("USD", PaymentRules.requireCurrency("usd"));
        assertEquals("EUR", PaymentRules.requireCurrency("  Eur  "));

        assertInvalidField(CommonErrorCode.INVALID_ARGUMENT, "currency",
                () -> PaymentRules.requireCurrency("US"));
        assertInvalidField(CommonErrorCode.INVALID_ARGUMENT, "currency",
                () -> PaymentRules.requireCurrency("US1"));
        assertInvalidField(CommonErrorCode.INVALID_ARGUMENT, "currency",
                () -> PaymentRules.requireCurrency(null));
    }

    @Test
    void requiresIdempotencyKeyLengthBetweenEightAndOneHundred() {
        assertEquals("abcdefgh", PaymentRules.requireIdempotencyKey("abcdefgh"));
        assertEquals("k".repeat(100), PaymentRules.requireIdempotencyKey("  " + "k".repeat(100) + " "));

        assertInvalidField(CommonErrorCode.INVALID_ARGUMENT, "idempotencyKey",
                () -> PaymentRules.requireIdempotencyKey("short"));
        assertInvalidField(CommonErrorCode.INVALID_ARGUMENT, "idempotencyKey",
                () -> PaymentRules.requireIdempotencyKey("k".repeat(101)));
        assertInvalidField(CommonErrorCode.INVALID_ARGUMENT, "idempotencyKey",
                () -> PaymentRules.requireIdempotencyKey("        "));
        assertInvalidField(CommonErrorCode.INVALID_ARGUMENT, "idempotencyKey",
                () -> PaymentRules.requireIdempotencyKey(null));
    }

    @Test
    void normalizesOptionalTextFields() {
        assertNull(PaymentRules.normalizeDescription(null));
        assertNull(PaymentRules.normalizeDescription("   "));
        assertEquals("订单说明", PaymentRules.normalizeDescription("  订单说明  "));

        assertNull(PaymentRules.normalizeReason(null));
        assertEquals("用户申请", PaymentRules.normalizeReason(" 用户申请 "));

        assertNull(PaymentRules.normalizeProviderReference("   "));
        assertEquals("pay_ref", PaymentRules.normalizeProviderReference(" pay_ref "));

        assertInvalidField(CommonErrorCode.INVALID_ARGUMENT, "description",
                () -> PaymentRules.normalizeDescription("d".repeat(201)));
        assertInvalidField(CommonErrorCode.INVALID_ARGUMENT, "reason",
                () -> PaymentRules.normalizeReason("r".repeat(201)));
        assertInvalidField(CommonErrorCode.INVALID_ARGUMENT, "providerReference",
                () -> PaymentRules.normalizeProviderReference("p".repeat(101)));
    }

    @Test
    void onlyPendingIntentCanConfirm() {
        java.time.Instant now = java.time.Instant.parse("2026-11-30T00:00:00Z");
        java.time.Instant future = now.plusSeconds(600);
        assertTrue(PaymentRules.canConfirm(
                PaymentIntentStatus.REQUIRES_CONFIRMATION, future, now));
        assertTrue(PaymentRules.canConfirm(
                PaymentIntentStatus.REQUIRES_CONFIRMATION, null, now));
        assertFalse(PaymentRules.canConfirm(
                PaymentIntentStatus.SUCCEEDED, future, now));
        assertFalse(PaymentRules.canConfirm(
                PaymentIntentStatus.FAILED, future, now));
        assertFalse(PaymentRules.canConfirm(
                PaymentIntentStatus.CANCELED, future, now));
        assertFalse(PaymentRules.canConfirm(
                PaymentIntentStatus.PARTIALLY_REFUNDED, future, now));
        assertFalse(PaymentRules.canConfirm(
                PaymentIntentStatus.REFUNDED, future, now));
    }

    @Test
    void expiredPendingIntentCannotConfirm() {
        java.time.Instant now = java.time.Instant.parse("2026-11-30T00:00:00Z");
        assertFalse(PaymentRules.canConfirm(
                PaymentIntentStatus.REQUIRES_CONFIRMATION, now.minusSeconds(1), now));
        assertFalse(PaymentRules.canConfirm(
                PaymentIntentStatus.REQUIRES_CONFIRMATION, now, now));
    }

    @Test
    void onlySucceededOrPartiallyRefundedIntentCanRefund() {
        assertTrue(PaymentRules.canRefund(PaymentIntentStatus.SUCCEEDED));
        assertTrue(PaymentRules.canRefund(PaymentIntentStatus.PARTIALLY_REFUNDED));
        assertFalse(PaymentRules.canRefund(PaymentIntentStatus.REQUIRES_CONFIRMATION));
        assertFalse(PaymentRules.canRefund(PaymentIntentStatus.FAILED));
        assertFalse(PaymentRules.canRefund(PaymentIntentStatus.CANCELED));
        assertFalse(PaymentRules.canRefund(PaymentIntentStatus.REFUNDED));
    }

    @Test
    void computesRefundedStatusFromCumulativeAmount() {
        assertEquals(PaymentIntentStatus.PARTIALLY_REFUNDED,
                PaymentRules.refundedStatus(1000L, 400L));
        assertEquals(PaymentIntentStatus.REFUNDED,
                PaymentRules.refundedStatus(1000L, 1000L));
        assertEquals(PaymentIntentStatus.REFUNDED,
                PaymentRules.refundedStatus(1000L, 1200L));
    }

    private static void assertInvalidAmount(Long amount) {
        assertInvalidField(CommonErrorCode.INVALID_ARGUMENT, "amount",
                () -> PaymentRules.requireAmount(amount));
    }

    private static void assertInvalidField(CommonErrorCode expectedCode, String field,
                                           Runnable action) {
        BareZenException exception = assertThrows(BareZenException.class, action::run);
        assertEquals(expectedCode, exception.errorCode());
        assertTrue(exception.details().containsKey(field));
    }
}