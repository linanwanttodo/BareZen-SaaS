package com.barezen.saas.subscription.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 对外的订阅视图。
 */
public record SubscriptionView(
        UUID id,
        UUID tenantId,
        UUID customerId,
        UUID planId,
        UUID priceId,
        String status,
        Instant currentPeriodStart,
        Instant currentPeriodEnd,
        boolean cancelAtPeriodEnd,
        Instant createdAt,
        Instant updatedAt,
        Instant canceledAt,
        Instant pausedAt) {
}
