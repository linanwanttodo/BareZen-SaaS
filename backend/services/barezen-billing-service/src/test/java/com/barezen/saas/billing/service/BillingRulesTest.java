package com.barezen.saas.billing.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.billing.invoice.InvoiceStatus;
import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * Billing 领域规则单元测试。
 */
class BillingRulesTest {

    private static final Instant PERIOD_START = Instant.parse("2026-03-01T00:00:00Z");
    private static final Instant PERIOD_END = Instant.parse("2026-04-01T00:00:00Z");

    @Test
    void normalizesCurrencyToUppercaseAndRejectsInvalidValues() {
        assertEquals("USD", BillingRules.requireCurrency("usd"));
        assertEquals("EUR", BillingRules.requireCurrency("  Eur  "));

        assertInvalid("currency", () -> BillingRules.requireCurrency("US"));
        assertInvalid("currency", () -> BillingRules.requireCurrency("US1"));
        assertInvalid("currency", () -> BillingRules.requireCurrency(null));
    }

    @Test
    void requiresStartBeforeEnd() {
        BillingRules.requirePeriod(PERIOD_START, PERIOD_END);

        assertInvalid("periodStart",
                () -> BillingRules.requirePeriod(null, PERIOD_END));
        assertInvalid("periodEnd",
                () -> BillingRules.requirePeriod(PERIOD_START, null));
        assertInvalid("periodEnd",
                () -> BillingRules.requirePeriod(PERIOD_START, PERIOD_START));
        assertInvalid("periodEnd",
                () -> BillingRules.requirePeriod(PERIOD_END, PERIOD_START));
    }

    @Test
    void requiresDueAtNotBeforePeriodStart() {
        BillingRules.requireDueAt(PERIOD_START, PERIOD_START);
        BillingRules.requireDueAt(PERIOD_END, PERIOD_START);

        assertInvalid("dueAt", () -> BillingRules.requireDueAt(null, PERIOD_START));
        assertInvalid("dueAt", () -> BillingRules.requireDueAt(
                PERIOD_START.minusSeconds(1), PERIOD_START));
    }

    @Test
    void acceptsQuantityBoundaries() {
        assertEquals(1, BillingRules.requireQuantity(1));
        assertEquals(1000, BillingRules.requireQuantity(1000));

        assertInvalid("quantity", () -> BillingRules.requireQuantity(0));
        assertInvalid("quantity", () -> BillingRules.requireQuantity(1001));
        assertInvalid("quantity", () -> BillingRules.requireQuantity(null));
    }

    @Test
    void acceptsUnitAmountBoundaries() {
        assertEquals(1L, BillingRules.requireUnitAmount(1L));
        assertEquals(100_000_000L, BillingRules.requireUnitAmount(100_000_000L));

        assertInvalid("unitAmount", () -> BillingRules.requireUnitAmount(0L));
        assertInvalid("unitAmount", () -> BillingRules.requireUnitAmount(100_000_001L));
        assertInvalid("unitAmount", () -> BillingRules.requireUnitAmount(null));
    }

    @Test
    void requiresPaymentAmountGreaterThanZero() {
        assertEquals(1L, BillingRules.requirePaymentAmount(1L));

        assertInvalid("amount", () -> BillingRules.requirePaymentAmount(0L));
        assertInvalid("amount", () -> BillingRules.requirePaymentAmount(-1L));
        assertInvalid("amount", () -> BillingRules.requirePaymentAmount(null));
    }

    @Test
    void computesLineAmountAndGuardsOverflow() {
        assertEquals(1500L, BillingRules.multiplyAmount(3, 500L));
        assertEquals(250L, BillingRules.multiplyAmount(1, 250L));
        assertEquals(1250L, BillingRules.addAmount(1000L, 250L));

        assertInvalid("unitAmount",
                () -> BillingRules.multiplyAmount(Integer.MAX_VALUE, Long.MAX_VALUE));
        assertInvalid("amount",
                () -> BillingRules.addAmount(Long.MAX_VALUE, 1L));
    }

    @Test
    void formatsPeriodAndInvoiceNumber() {
        assertEquals("202603", BillingRules.periodKey(PERIOD_START));
        assertEquals("202603", BillingRules.periodKey(Instant.parse("2026-03-31T23:59:59Z")));
        assertEquals("INV-202603-000001", BillingRules.invoiceNumber("202603", 1L));
        assertEquals("INV-202603-000042", BillingRules.invoiceNumber("202603", 42L));
        assertEquals("INV-202603-1234567", BillingRules.invoiceNumber("202603", 1_234_567L));

        assertThrows(IllegalArgumentException.class,
                () -> BillingRules.invoiceNumber("2026-03", 1L));
        assertThrows(IllegalArgumentException.class,
                () -> BillingRules.invoiceNumber("202603", 0L));
    }

    @Test
    void draftNumberIsUniqueAndFitsColumn() {
        String first = BillingRules.draftNumber();
        String second = BillingRules.draftNumber();

        assertTrue(first.startsWith("DRAFT-"));
        assertTrue(first.length() <= 30);
        assertNotEquals(first, second);
    }

    @Test
    void checksAllowedStatusTransitions() {
        assertTrue(BillingRules.canEditLines(InvoiceStatus.DRAFT));
        assertFalse(BillingRules.canEditLines(InvoiceStatus.OPEN));
        assertFalse(BillingRules.canEditLines(InvoiceStatus.PAID));
        assertFalse(BillingRules.canEditLines(InvoiceStatus.VOID));

        assertTrue(BillingRules.canFinalize(InvoiceStatus.DRAFT));
        assertFalse(BillingRules.canFinalize(InvoiceStatus.OPEN));

        assertTrue(BillingRules.canPay(InvoiceStatus.OPEN));
        assertTrue(BillingRules.canPay(InvoiceStatus.PAID));
        assertFalse(BillingRules.canPay(InvoiceStatus.DRAFT));
        assertFalse(BillingRules.canPay(InvoiceStatus.VOID));

        assertTrue(BillingRules.canVoid(InvoiceStatus.DRAFT));
        assertTrue(BillingRules.canVoid(InvoiceStatus.OPEN));
        assertFalse(BillingRules.canVoid(InvoiceStatus.PAID));
        assertFalse(BillingRules.canVoid(InvoiceStatus.VOID));
    }

    @Test
    void computesPaymentStatusFromCumulativeAmount() {
        assertEquals(InvoiceStatus.OPEN, BillingRules.paymentStatus(1000L, 400L));
        assertEquals(InvoiceStatus.PAID, BillingRules.paymentStatus(1000L, 1000L));
    }

    private static void assertInvalid(String field, Runnable action) {
        BareZenException exception = assertThrows(BareZenException.class, action::run);
        assertEquals(CommonErrorCode.INVALID_ARGUMENT, exception.errorCode());
        assertTrue(exception.details().containsKey(field),
                "期望 details 包含字段 " + field + "，实际 " + exception.details());
    }
}