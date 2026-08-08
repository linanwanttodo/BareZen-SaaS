package com.barezen.saas.catalog.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 对外的产品视图，只包含安全字段。
 */
public record ProductView(
        UUID id,
        UUID tenantId,
        String code,
        String name,
        String description,
        String status,
        Instant createdAt,
        Instant updatedAt) {
}
