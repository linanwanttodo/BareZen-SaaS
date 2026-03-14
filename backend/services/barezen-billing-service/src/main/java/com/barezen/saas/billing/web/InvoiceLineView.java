package com.barezen.saas.billing.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 对外的账单明细视图。
 */
public record InvoiceLineView(
        UUID id,
        String description,
        int quantity,
        long unitAmount,
        long amount,
        Instant createdAt) {
}