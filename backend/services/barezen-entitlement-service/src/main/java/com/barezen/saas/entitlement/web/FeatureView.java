package com.barezen.saas.entitlement.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 对外的功能项视图。
 */
public record FeatureView(
        UUID id,
        UUID tenantId,
        String code,
        String name,
        String type,
        Instant createdAt) {
}
