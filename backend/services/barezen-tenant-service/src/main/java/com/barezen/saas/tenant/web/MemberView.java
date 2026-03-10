package com.barezen.saas.tenant.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 对外的租户成员视图，只包含安全字段。
 */
public record MemberView(
        UUID id,
        UUID tenantId,
        UUID userId,
        String role,
        String status,
        Instant createdAt) {
}