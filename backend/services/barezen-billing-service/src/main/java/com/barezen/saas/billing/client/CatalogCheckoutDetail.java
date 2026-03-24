package com.barezen.saas.billing.client;

import java.util.UUID;

/**
 * 目录结账数据，与目录服务内部契约一致。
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