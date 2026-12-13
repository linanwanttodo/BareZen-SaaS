package com.barezen.saas.subscription.client;

import java.util.Optional;
import java.util.UUID;

/**
 * Payment 内部接口客户端。
 */
public interface PaymentClient {

    /**
     * 按 ID 查询支付意图，不存在时返回空。
     */
    Optional<PaymentIntent> findById(UUID paymentIntentId);

    /**
     * 按租户与幂等键查询支付意图，不存在时返回空。
     * 幂等键只在租户内唯一，查询必须同时携带租户。
     */
    Optional<PaymentIntent> findByIdempotencyKey(UUID tenantId, String idempotencyKey);

    /**
     * 把支付意图关联到订阅。
     */
    PaymentIntent linkSubscription(UUID paymentIntentId, UUID subscriptionId);

    /**
     * 续费占用：只有未关联订阅的成功支付意图可以被原子占用，
     * 已用于结账或历史续费的意图返回 409。
     */
    PaymentIntent claimForRenewal(UUID paymentIntentId, UUID subscriptionId);

    /**
     * 创建支付意图。相同幂等键由支付服务返回已有记录。
     */
    PaymentIntent createIntent(CreatePaymentIntentCommand command);

    /**
     * 确认支付意图。
     */
    PaymentIntent confirmIntent(UUID paymentIntentId, String providerReference);

    /**
     * 发起渠道支付。
     */
    PaymentIntent initiateIntent(UUID paymentIntentId, String successUrl, String cancelUrl);

    /**
     * 查询渠道支付结果。
     */
    PaymentIntent syncIntent(UUID paymentIntentId);
}