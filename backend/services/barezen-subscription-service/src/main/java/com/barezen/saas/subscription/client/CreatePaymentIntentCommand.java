package com.barezen.saas.subscription.client;

import java.util.UUID;

/**
 * 创建支付意图的请求。金额与币种由目录服务决定。
 */
public record CreatePaymentIntentCommand(
        UUID tenantId,
        UUID customerId,
        UUID subscriptionId,
        long amount,
        String currency,
        String description,
        String idempotencyKey,
        String provider) {

    public CreatePaymentIntentCommand(UUID tenantId, UUID customerId, UUID subscriptionId,
                                      long amount, String currency, String description,
                                      String idempotencyKey) {
        this(tenantId, customerId, subscriptionId, amount, currency, description,
                idempotencyKey, null);
    }
}