package com.barezen.saas.billing.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 内部创建账单请求。
 */
public record CreateInvoiceRequest(
        UUID tenantId,
        UUID customerId,
        UUID subscriptionId,
        String currency,
        Instant periodStart,
        Instant periodEnd,
        Instant dueAt) {
}