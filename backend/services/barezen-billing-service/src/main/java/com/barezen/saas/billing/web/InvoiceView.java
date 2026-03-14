package com.barezen.saas.billing.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 对外的账单视图，包含账单明细。
 */
public record InvoiceView(
        UUID id,
        UUID tenantId,
        UUID customerId,
        UUID subscriptionId,
        String number,
        String status,
        String currency,
        long subtotal,
        long total,
        long amountPaid,
        Instant periodStart,
        Instant periodEnd,
        Instant dueAt,
        Instant createdAt,
        Instant updatedAt,
        List<InvoiceLineView> lines) {
}