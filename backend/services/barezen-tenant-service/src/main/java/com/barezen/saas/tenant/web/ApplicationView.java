package com.barezen.saas.tenant.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 对外的开发者应用视图，只包含安全字段。
 */
public record ApplicationView(
        UUID id,
        UUID tenantId,
        String name,
        String clientId,
        String apiKeyPrefix,
        String apiKey,
        String apiSecret,
        String status,
        Instant createdAt) {
}