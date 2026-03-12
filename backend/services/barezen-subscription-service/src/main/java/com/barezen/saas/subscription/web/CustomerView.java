package com.barezen.saas.subscription.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 对外的客户视图，只包含安全字段。
 */
public record CustomerView(
        UUID id,
        UUID tenantId,
        String email,
        String name,
        String externalRef,
        String status,
        Instant createdAt,
        Instant updatedAt) {
}
