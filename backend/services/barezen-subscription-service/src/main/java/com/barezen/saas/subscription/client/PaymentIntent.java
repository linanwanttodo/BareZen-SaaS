package com.barezen.saas.subscription.client;

import java.util.UUID;

/**
 * Payment 内部接口返回的支付意图。
 *
 * <p>时间字段保留为字符串，编排流程不使用它们。</p>
 */
public record PaymentIntent(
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
        String createdAt,
        String updatedAt) {
}