package com.barezen.saas.billing.service;

import java.time.Instant;
import java.util.UUID;

/**
 * 订阅周期账单生成命令。
 */
public record SubscriptionInvoiceCommand(
        UUID tenantId,
        UUID customerId,
        UUID subscriptionId,
        UUID planId,
        UUID priceId,
        Instant periodStart,
        Instant periodEnd,
        boolean trial,
        boolean archivedPriceAllowed) {
}