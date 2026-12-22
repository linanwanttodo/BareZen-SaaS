package com.barezen.saas.billing.web;

import java.util.Map;

/**
 * 租户账单统计：金额按币种拆分，避免不同币种直接相加。
 */
public record TenantBillingStats(
        long invoices,
        long paidInvoices,
        Map<String, Long> paidByCurrency) {
}
