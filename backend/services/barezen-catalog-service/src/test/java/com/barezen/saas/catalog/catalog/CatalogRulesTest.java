package com.barezen.saas.catalog.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.catalog.plan.BillingInterval;
import com.barezen.saas.catalog.price.PriceType;
import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import org.junit.jupiter.api.Test;

/**
 * Catalog 领域规则单元测试。
 */
class CatalogRulesTest {

    @Test
    void acceptsValidCodes() {
        assertTrue(CatalogRules.isValidCode("ab"));
        assertTrue(CatalogRules.isValidCode("starter"));
        assertTrue(CatalogRules.isValidCode("starter-monthly"));
        assertTrue(CatalogRules.isValidCode("a1-2b"));
        assertTrue(CatalogRules.isValidCode("a" + "b".repeat(48)));
    }

    @Test
    void rejectsInvalidCodes() {
        assertFalse(CatalogRules.isValidCode(null));
        assertFalse(CatalogRules.isValidCode(""));
        assertFalse(CatalogRules.isValidCode("a"));
        assertFalse(CatalogRules.isValidCode("1abc"));
        assertFalse(CatalogRules.isValidCode("-abc"));
        assertFalse(CatalogRules.isValidCode("ABC"));
        assertFalse(CatalogRules.isValidCode("a_b"));
        assertFalse(CatalogRules.isValidCode("a b"));
        assertFalse(CatalogRules.isValidCode("a" + "b".repeat(49)));
    }

    @Test
    void parsesAllowedBillingIntervals() {
        assertEquals(BillingInterval.MONTH, CatalogRules.parseBillingInterval("MONTH"));
        assertEquals(BillingInterval.YEAR, CatalogRules.parseBillingInterval("YEAR"));
    }

    @Test
    void rejectsUnknownBillingIntervals() {
        for (String interval : new String[] {null, "", "WEEK", "month"}) {
            BareZenException exception = assertThrows(BareZenException.class,
                    () -> CatalogRules.parseBillingInterval(interval));
            assertEquals(CommonErrorCode.INVALID_ARGUMENT, exception.errorCode());
            assertTrue(exception.details().containsKey("billingInterval"));
        }
    }

    @Test
    void acceptsIntervalCountWithinRange() {
        assertEquals(1, CatalogRules.requireIntervalCount(1));
        assertEquals(12, CatalogRules.requireIntervalCount(12));
    }

    @Test
    void rejectsIntervalCountOutOfRange() {
        for (Integer count : new Integer[] {null, 0, 13, -1}) {
            BareZenException exception = assertThrows(BareZenException.class,
                    () -> CatalogRules.requireIntervalCount(count));
            assertEquals(CommonErrorCode.INVALID_ARGUMENT, exception.errorCode());
            assertTrue(exception.details().containsKey("intervalCount"));
        }
    }

    @Test
    void acceptsUppercaseCurrency() {
        assertEquals("CNY", CatalogRules.requireCurrency("CNY"));
        assertEquals("USD", CatalogRules.requireCurrency("USD"));
    }

    @Test
    void rejectsInvalidCurrency() {
        for (String currency : new String[] {null, "", "cny", "CN", "CNYY", "C1Y"}) {
            BareZenException exception = assertThrows(BareZenException.class,
                    () -> CatalogRules.requireCurrency(currency));
            assertEquals(CommonErrorCode.INVALID_ARGUMENT, exception.errorCode());
            assertTrue(exception.details().containsKey("currency"));
        }
    }

    @Test
    void acceptsUnitAmountWithinRange() {
        assertEquals(1L, CatalogRules.requireUnitAmount(1L));
        assertEquals(100_000_000L, CatalogRules.requireUnitAmount(100_000_000L));
    }

    @Test
    void rejectsUnitAmountOutOfRange() {
        for (Long amount : new Long[] {null, 0L, -1L, 100_000_001L}) {
            BareZenException exception = assertThrows(BareZenException.class,
                    () -> CatalogRules.requireUnitAmount(amount));
            assertEquals(CommonErrorCode.INVALID_ARGUMENT, exception.errorCode());
            assertTrue(exception.details().containsKey("unitAmount"));
        }
    }

    @Test
    void parsesAllowedPriceTypes() {
        assertEquals(PriceType.RECURRING, CatalogRules.parsePriceType("RECURRING"));
        assertEquals(PriceType.ONE_TIME, CatalogRules.parsePriceType("ONE_TIME"));
    }

    @Test
    void rejectsUnknownPriceTypes() {
        for (String type : new String[] {null, "", "FREE", "recurring"}) {
            BareZenException exception = assertThrows(BareZenException.class,
                    () -> CatalogRules.parsePriceType(type));
            assertEquals(CommonErrorCode.INVALID_ARGUMENT, exception.errorCode());
            assertTrue(exception.details().containsKey("type"));
        }
    }

    @Test
    void normalizesDescription() {
        assertEquals(null, CatalogRules.normalizeDescription(null));
        assertEquals(null, CatalogRules.normalizeDescription("   "));
        assertEquals("入门版", CatalogRules.normalizeDescription("  入门版  "));

        BareZenException exception = assertThrows(BareZenException.class,
                () -> CatalogRules.normalizeDescription("x".repeat(501)));
        assertEquals(CommonErrorCode.INVALID_ARGUMENT, exception.errorCode());
        assertTrue(exception.details().containsKey("description"));
    }
}
