package com.barezen.saas.catalog.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 对外的价格视图。金额单位为分。
 */
public record PriceView(
        UUID id,
        UUID tenantId,
        UUID planId,
        String currency,
        long unitAmount,
        String type,
        String status,
        Instant createdAt) {
}
