package com.barezen.saas.subscription.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 对外的结账会话视图。
 */
public record CheckoutSessionView(
        UUID id,
        UUID tenantId,
        UUID customerId,
        UUID planId,
        UUID priceId,
        String status,
        String successUrl,
        String cancelUrl,
        Instant expiresAt,
        Instant createdAt,
        Instant completedAt,
        String paymentReference) {
}
