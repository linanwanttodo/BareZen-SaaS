package com.barezen.saas.catalog.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 对外的套餐视图，只包含安全字段。
 */
public record PlanView(
        UUID id,
        UUID tenantId,
        UUID productId,
        String code,
        String name,
        String billingInterval,
        int intervalCount,
        String status,
        Instant createdAt,
        Instant updatedAt) {
}
