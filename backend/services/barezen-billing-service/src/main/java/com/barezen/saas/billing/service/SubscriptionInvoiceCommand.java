package com.barezen.saas.billing.service;

import java.time.Instant;
import java.util.UUID;

/**
 * 订阅周期账单生成命令。
 *
 * <p>created 与 renewed 事件都按已持有订阅出账：新购归档价的拦截在结账完成侧，
 * 支付成功后价格才被归档的竞态必须照常出账。</p>
 */
public record SubscriptionInvoiceCommand(
        UUID tenantId,
        UUID customerId,
        UUID subscriptionId,
        UUID planId,
        UUID priceId,
        Instant periodStart,
        Instant periodEnd,
        boolean trial) {
}
