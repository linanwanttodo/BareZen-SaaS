package com.barezen.saas.catalog.web;

import java.util.UUID;

/**
 * 结账展示所需的目录数据。
 *
 * <p>{@code active} 表示产品、套餐与价格三者都处于 ACTIVE 状态。</p>
 */
public record CheckoutDetailView(
        UUID productId,
        String productName,
        UUID planId,
        String planName,
        String billingInterval,
        int intervalCount,
        UUID priceId,
        long unitAmount,
        String currency,
        boolean active) {
}