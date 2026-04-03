package com.barezen.saas.payment.web;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * 内部创建支付意图请求。
 */
public record CreatePaymentIntentRequest(
        @NotNull(message = "租户 ID 不能为空")
        UUID tenantId,

        @NotNull(message = "客户 ID 不能为空")
        UUID customerId,

        UUID subscriptionId,

        @NotNull(message = "金额不能为空")
        Long amount,

        String currency,

        String description,

        String idempotencyKey,
        String provider) {

    public CreatePaymentIntentRequest(UUID tenantId, UUID customerId, UUID subscriptionId,
                                      Long amount, String currency, String description,
                                      String idempotencyKey) {
        this(tenantId, customerId, subscriptionId, amount, currency, description,
                idempotencyKey, null);
    }
}