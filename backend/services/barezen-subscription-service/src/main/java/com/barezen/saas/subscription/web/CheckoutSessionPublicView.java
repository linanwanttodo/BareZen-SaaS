package com.barezen.saas.subscription.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 公开结账会话视图。
 *
 * <p>只包含买家展示所需字段，不返回租户、客户、套餐、价格或支付渠道的内部标识。</p>
 */
public record CheckoutSessionPublicView(
        UUID sessionId,
        String status,
        Instant expiresAt,
        String customerEmail,
        String productName,
        String planName,
        long amount,
        String currency,
        String billingInterval,
        int intervalCount,
        String successUrl,
        String cancelUrl,
        String subscriptionId,
        Instant completedAt) {
}