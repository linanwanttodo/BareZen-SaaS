package com.barezen.saas.billing.web;

import java.time.LocalDate;

/**
 * 账单日趋势点。
 *
 * <p>金额单位为最小货币单位；作废账单不计入开票金额。</p>
 */
public record InvoiceTrendPoint(
        LocalDate day,
        String currency,
        long invoiceCount,
        long invoicedTotal,
        long paidTotal) {
}
