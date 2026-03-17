package com.barezen.saas.webhook.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 端点视图，secret 只返回掩码。
 */
public record EndpointView(
        UUID id,
        UUID tenantId,
        String url,
        String secret,
        List<String> events,
        String status,
        Instant createdAt,
        Instant updatedAt) {
}