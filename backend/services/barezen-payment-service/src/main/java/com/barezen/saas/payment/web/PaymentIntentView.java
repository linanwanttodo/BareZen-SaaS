package com.barezen.saas.payment.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 对外的支付意图视图。
 *
 * <p>不包含渠道内部引用与幂等键，避免泄露支付渠道数据。</p>
 */
public record PaymentIntentView(
        UUID id,
        UUID tenantId,
        UUID customerId,
        UUID subscriptionId,
        long amount,
        String currency,
        String status,
        String provider,
        String clientPayload,
        String description,
        Instant createdAt,
        Instant expiresAt,
        Instant updatedAt,
        long refundedAmount) {
}