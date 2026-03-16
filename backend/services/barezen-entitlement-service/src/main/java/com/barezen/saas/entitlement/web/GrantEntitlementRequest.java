package com.barezen.saas.entitlement.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 内部授权客户权益请求。
 */
public record GrantEntitlementRequest(
        UUID tenantId,
        UUID customerId,
        String featureCode,
        Long limitValue,
        Instant periodStart,
        Instant periodEnd) {
}