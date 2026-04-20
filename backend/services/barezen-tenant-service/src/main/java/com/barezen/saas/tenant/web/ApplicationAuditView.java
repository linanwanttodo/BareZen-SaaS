package com.barezen.saas.tenant.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 应用审计视图。
 */
public record ApplicationAuditView(
        UUID id,
        UUID applicationId,
        String action,
        String actor,
        String detail,
        Instant createdAt) {
}
