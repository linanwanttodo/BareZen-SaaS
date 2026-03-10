package com.barezen.saas.tenant.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 对外的租户视图，只包含安全字段。
 */
public record TenantView(
        UUID id,
        String name,
        String slug,
        String status,
        Instant createdAt,
        Instant updatedAt) {
}