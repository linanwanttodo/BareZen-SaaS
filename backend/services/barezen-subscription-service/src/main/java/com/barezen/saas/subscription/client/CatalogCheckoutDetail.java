package com.barezen.saas.subscription.client;

import java.util.UUID;

/**
 * Catalog 内部接口返回的结账展示数据。
 */
public record CatalogCheckoutDetail(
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