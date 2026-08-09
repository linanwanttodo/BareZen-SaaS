package com.barezen.saas.entitlement.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 对外的套餐功能绑定视图。
 */
public record PlanFeatureView(
        UUID id,
        UUID tenantId,
        UUID planId,
        String featureCode,
        Long limitValue,
        Instant createdAt) {
}
