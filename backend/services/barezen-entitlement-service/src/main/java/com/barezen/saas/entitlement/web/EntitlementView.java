package com.barezen.saas.entitlement.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 对外的客户权益视图。
 */
public record EntitlementView(
        UUID id,
        UUID tenantId,
        UUID customerId,
        String featureCode,
        Long limitValue,
        long usedValue,
        Instant periodStart,
        Instant periodEnd,
        String status,
        Instant createdAt,
        Instant updatedAt) {
}